import { describe, expect, it, vi } from 'vitest';
import { AssistantState, type QuestionStream } from './assistant.svelte.js';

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
	const state = new AssistantState(fetchFunc, (url) => {
		const s = new FakeStream(url);
		streams.push(s);
		return s;
	});
	return { state, calls, streams };
}

const created = (id: string, extra = {}) =>
	new Response(JSON.stringify({ id, text: 'q', state: 'queued', position: 2, ...extra }), {
		status: 201
	});
const tick = () => new Promise((r) => setTimeout(r, 0));

describe('the assistant', () => {
	it('probes with a blank Question: 400 is on, 404 is off', async () => {
		const on = setup([new Response(null, { status: 400 })]);
		await on.state.probe();
		expect(on.state.available).toBe(true);
		expect(on.calls[0].body).toEqual({ text: '' });

		const off = setup([new Response(null, { status: 404 })]);
		await off.state.probe();
		expect(off.state.available).toBe(false);
	});

	it('shows the queue position, then streams the program in chunks and judges it only when the stream closes', async () => {
		const { state, calls, streams } = setup([created('a')]);
		await state.ask('  What is a jig?  ');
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
		await state.ask('Q');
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
		await state.ask('Q');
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
		await state.ask('Q');
		streams[0].send('answered', { text: BAD });
		await tick();
		expect(state.phase).toBe('fallback');
	});

	it('takes an answer from the cache that comes with the Question', async () => {
		const { state, streams } = setup([created('a', { state: 'answered', program: GOOD })]);
		await state.ask('Q');
		expect(state.phase).toBe('answered');
		expect(streams).toHaveLength(0);
	});

	it('reports a failure with its message', async () => {
		const { state, streams } = setup([created('a')]);
		await state.ask('Q');
		streams[0].send('failed', { text: 'The model timed out.' });
		expect(state.phase).toBe('failed');
		expect(state.message).toBe('The model timed out.');
	});

	it('says how long to wait on 429 and that the assistant is away on 503', async () => {
		const limited = setup([new Response(null, { status: 429, headers: { 'Retry-After': '30' } })]);
		await limited.state.ask('Q');
		expect(limited.state.phase).toBe('refused');
		expect(limited.state.message).toContain('30 s');

		const away = setup([new Response(null, { status: 503 })]);
		await away.state.ask('Q');
		expect(away.state.message).toMatch(/not available/);
	});

	it('cancels: the stream closes, the Question is deleted and a late event counts for nothing', async () => {
		const { state, calls, streams } = setup([created('a')]);
		await state.ask('Q');
		await state.cancel();
		expect(state.phase).toBe('cancelled');
		expect(streams[0].closed).toBe(true);
		expect(calls.at(-1)).toMatchObject({ method: 'DELETE', url: '/api/explore/questions/a' });
		streams[0].send('answered', { text: GOOD });
		expect(state.phase).toBe('cancelled');
	});

	it('ignores a Question while another is under way', async () => {
		const { state, calls } = setup([created('a')]);
		await state.ask('Q');
		await state.ask('Another');
		expect(calls.filter((c) => c.method === 'POST')).toHaveLength(1);
	});
});
