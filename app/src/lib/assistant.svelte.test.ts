import { describe, expect, it, vi } from 'vitest';
import { Assistant, MAX_TURNS, Turn, type QuestionStream } from './assistant.svelte.js';

const GOOD = `root = Stack([heading, note])
heading = Heading("Jigs", 2)
note = Text("Jigs are in 6/8.")`;
const BAD = `root = Stack([x])\nx = Gauge(3)`;

class FakeStream implements QuestionStream {
	listeners: Record<string, ((e: MessageEvent) => void)[]> = {};
	onerror: ((e: Event) => void) | null = null;
	readyState = 1;
	closed = false;
	constructor(readonly url: string) {}
	addEventListener(type: string, listener: (e: MessageEvent) => void) {
		(this.listeners[type] ??= []).push(listener);
	}
	close() {
		this.closed = true;
		this.readyState = 2;
	}
	send(type: string, data: unknown = {}) {
		if (this.closed) return;
		for (const l of this.listeners[type] ?? [])
			l({ data: JSON.stringify(data) } as unknown as MessageEvent);
	}
}

function setup(posts: Response[] = []) {
	const calls: { method: string; url: string; body?: Record<string, unknown> }[] = [];
	const streams: FakeStream[] = [];
	const fetchFunc = (async (url: string, init: RequestInit) => {
		calls.push({
			method: init.method!,
			url,
			body: init.body ? JSON.parse(init.body as string) : undefined
		});
		if (init.method === 'POST') return posts.shift() ?? new Response(null, { status: 500 });
		return new Response('{}');
	}) as unknown as typeof fetch;
	const open = (url: string) => {
		const s = new FakeStream(url);
		streams.push(s);
		return s;
	};
	const state = new Turn(fetchFunc, open);
	const thread = new Assistant(fetchFunc, open);
	return { state, thread, calls, streams };
}

const created = (id: string, extra = {}) =>
	new Response(JSON.stringify({ id, text: 'q', state: 'queued', position: 2, ...extra }), {
		status: 201
	});
const tick = () => new Promise((r) => setTimeout(r, 0));

describe('a turn', () => {
	it('probes with a blank Question: 400 is on, 404 is off', async () => {
		const on = setup([new Response(null, { status: 400 })]);
		await on.thread.probe();
		expect(on.thread.available).toBe(true);
		expect(on.calls[0].body).toEqual({ text: '' });

		const off = setup([new Response(null, { status: 404 })]);
		await off.thread.probe();
		expect(off.thread.available).toBe(false);
	});

	it('shows the queue position, then streams the program in chunks and judges it only when the stream closes', async () => {
		const { state, calls, streams } = setup([created('a')]);
		await state.start('What is a jig?');
		expect(calls[0].body).toEqual({ text: 'What is a jig?' });
		expect(state.phase).toBe('queued');
		expect(state.position).toBe(2);

		streams[0].send('progress', { position: 1 });
		expect(state.position).toBe(1);
		streams[0].send('progress', { position: 0 });
		expect(state.phase).toBe('answering');

		for (const chunk of GOOD.match(/[\s\S]{1,9}/g)!) {
			streams[0].send('text', { text: chunk });
			// still arriving: the program grows, it is never judged, replaced or repaired
			expect(state.streaming).toBe(true);
			expect(state.repairing).toBe(false);
			expect(state.phase).toBe('answering');
		}
		expect(GOOD.startsWith(state.program)).toBe(true);
		expect(calls.filter((c) => c.method === 'POST')).toHaveLength(1);

		streams[0].send('answered', { text: GOOD });
		expect(state.phase).toBe('answered');
		expect(state.streaming).toBe(false);
		expect(state.program).toBe(GOOD);
		expect(streams[0].closed).toBe(true);
		expect(calls.filter((c) => c.method === 'POST')).toHaveLength(1);
	});

	it('repairs a malformed program once, with the parser errors, and shows the repaired one', async () => {
		const { state, calls, streams } = setup([created('a'), created('b')]);
		await state.start('Q');
		streams[0].send('text', { text: BAD });
		streams[0].send('answered', { text: BAD });
		await tick();

		expect(state.repairing).toBe(true);
		expect(state.program).toBe('');
		const repair = calls.filter((c) => c.method === 'POST')[1].body as {
			repairOf: string;
			errors: string[];
			text: string;
		};
		expect(repair.repairOf).toBe('a');
		expect(repair.text).toBe('Q');
		expect(repair.errors[0]).toMatch(/unknown-component, statement x, component Gauge/);

		await vi.waitFor(() => expect(streams).toHaveLength(2));
		streams[1].send('answered', { text: GOOD });
		expect(state.phase).toBe('answered');
		expect(state.repairing).toBe(false);
		expect(state.program).toBe(GOOD);
	});

	it('falls back to text when the repair is malformed too, and does not repair again', async () => {
		const { state, calls, streams } = setup([created('a'), created('b')]);
		await state.start('Q');
		streams[0].send('answered', { text: BAD });
		await vi.waitFor(() => expect(streams).toHaveLength(2));
		streams[1].send('answered', { text: BAD });

		expect(state.phase).toBe('fallback');
		expect(state.program).toBe('');
		expect(state.message).toMatch(/could not be shown/);
		expect(calls.filter((c) => c.method === 'POST')).toHaveLength(2);
	});

	it('falls back when the repair is refused', async () => {
		const { state, streams } = setup([created('a'), new Response(null, { status: 429 })]);
		await state.start('Q');
		streams[0].send('answered', { text: BAD });
		await tick();
		expect(state.phase).toBe('fallback');
	});

	it('takes an answer from the cache that comes with the Question', async () => {
		const { state, streams } = setup([created('a', { state: 'answered', program: GOOD })]);
		await state.start('Q');
		expect(state.phase).toBe('answered');
		expect(streams).toHaveLength(0);
	});

	it('reports a failure with its message', async () => {
		const { state, streams } = setup([created('a')]);
		await state.start('Q');
		streams[0].send('failed', { text: 'The model timed out.' });
		expect(state.phase).toBe('failed');
		expect(state.message).toBe('The model timed out.');
	});

	it('says how long to wait on 429 and that the assistant is away on 503', async () => {
		const limited = setup([new Response(null, { status: 429, headers: { 'Retry-After': '30' } })]);
		await limited.state.start('Q');
		expect(limited.state.phase).toBe('refused');
		expect(limited.state.message).toContain('30 s');

		const away = setup([new Response(null, { status: 503 })]);
		await away.state.start('Q');
		expect(away.state.message).toMatch(/not available/);
	});

	it('cancels: the stream closes, the Question is deleted and a late event counts for nothing', async () => {
		const { state, calls, streams } = setup([created('a')]);
		await state.start('Q');
		await state.cancel();
		expect(state.phase).toBe('cancelled');
		expect(streams[0].closed).toBe(true);
		expect(calls.at(-1)).toMatchObject({ method: 'DELETE', url: '/api/explore/questions/a' });
		streams[0].send('answered', { text: GOOD });
		expect(state.phase).toBe('cancelled');
	});
});

describe('the assistant thread', () => {
	it('probes with a blank Question: 400 is on, 404 is off', async () => {
		const on = setup([new Response(null, { status: 400 })]);
		await on.thread.probe();
		expect(on.thread.available).toBe(true);
		expect(on.calls[0].body).toEqual({ text: '' });

		const off = setup([new Response(null, { status: 404 })]);
		await off.thread.probe();
		expect(off.thread.available).toBe(false);
	});

	it('adds a turn for a second Question and leaves the first unchanged', async () => {
		const { thread, streams } = setup([created('a'), created('b')]);
		await thread.ask('First');
		streams[0].send('answered', { text: GOOD });
		const first = thread.turns[0];
		expect(first.phase).toBe('answered');
		await thread.ask('Second');
		expect(thread.turns).toHaveLength(2);
		expect(thread.turns[0]).toBe(first);
		expect(first).toMatchObject({ text: 'First', phase: 'answered', program: GOOD });
		expect(thread.turns[1]).toMatchObject({ text: 'Second', phase: 'queued' });
		streams[1].send('answered', { text: GOOD });
		expect(first.text).toBe('First');
		expect(thread.busy).toBe(false);
	});

	it('ignores a blank Question and one asked while the last turn is under way', async () => {
		const { thread, calls } = setup([created('a')]);
		await thread.ask('   ');
		expect(thread.turns).toHaveLength(0);
		await thread.ask('  Q  ');
		expect(calls[0].body).toEqual({ text: 'Q' });
		expect(thread.busy).toBe(true);
		await thread.ask('Another');
		expect(thread.turns).toHaveLength(1);
		expect(calls.filter((c) => c.method === 'POST')).toHaveLength(1);
	});

	it('sends only the text of each Question, and a repair its own program id and errors', async () => {
		const { thread, calls, streams } = setup([created('a'), created('b'), created('c')]);
		await thread.ask('First');
		streams[0].send('answered', { text: GOOD });
		await thread.ask('Second');
		streams[1].send('answered', { text: BAD });
		await tick();
		const posts = calls.filter((c) => c.method === 'POST').map((c) => c.body);
		expect(posts[0]).toEqual({ text: 'First' });
		expect(posts[1]).toEqual({ text: 'Second' });
		expect(Object.keys(posts[2]!).sort()).toEqual(['errors', 'repairOf', 'text']);
		expect(posts[2]).toMatchObject({ text: 'Second', repairOf: 'b' });
		expect(JSON.stringify(posts[2])).not.toContain('First');
	});

	it('cancels the busy turn only', async () => {
		const { thread, calls } = setup([created('a')]);
		await thread.ask('Q');
		await thread.cancel();
		expect(thread.turns[0].phase).toBe('cancelled');
		expect(calls.at(-1)).toMatchObject({ method: 'DELETE', url: '/api/explore/questions/a' });
	});

	it('keeps at most MAX_TURNS turns, dropping the oldest', async () => {
		const posts = Array.from({ length: MAX_TURNS + 1 }, (_, i) => created(`q${i}`));
		const { thread, streams } = setup(posts);
		for (let i = 0; i <= MAX_TURNS; i++) {
			await thread.ask(`Q${i}`);
			streams[i].send('answered', { text: GOOD });
		}
		expect(thread.turns).toHaveLength(MAX_TURNS);
		expect(thread.turns[0].text).toBe('Q1');
		expect(thread.turns.at(-1)?.text).toBe(`Q${MAX_TURNS}`);
	});

	it('clears the thread and ends its turns', async () => {
		const { thread, streams } = setup([created('a')]);
		await thread.ask('Q');
		const turn = thread.turns[0];
		thread.clear();
		expect(thread.turns).toHaveLength(0);
		expect(streams[0].closed).toBe(true);
		streams[0].send('answered', { text: GOOD });
		expect(turn.phase).toBe('queued');
	});
});
