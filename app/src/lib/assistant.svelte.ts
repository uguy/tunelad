import * as api from './api.js';
import { judge } from './explore/openui/answer.js';

/** The part of `EventSource` the assistant uses, so a test can stand in for it. */
export interface QuestionStream {
	addEventListener(type: string, listener: (event: MessageEvent) => void): void;
	close(): void;
	onerror: ((event: Event) => void) | null;
	readyState: number;
}

interface QuestionResource {
	id: string;
	text: string;
	state: 'queued' | 'answering' | 'answered' | 'failed' | 'cancelled';
	program?: string;
	position?: number;
	message?: string;
}

/**
 * - idle: nothing asked yet (or cleared)
 * - queued, answering: the program is arriving
 * - answered: a valid program, complete
 * - fallback: the program stayed malformed after the one repair: a plain text is shown instead
 * - failed, cancelled, refused: the Question ended without an answer; `message` says why
 */
export type Phase =
	'idle' | 'queued' | 'answering' | 'answered' | 'fallback' | 'failed' | 'cancelled' | 'refused';

/** How many times a broken stream is picked up again before the Question is given up. */
const RECONNECTS = 3;

const FINAL = new Set<Phase>(['answered', 'fallback', 'failed', 'cancelled', 'refused', 'idle']);

/** How many turns the thread keeps; the oldest is dropped beyond it. */
export const MAX_TURNS = 20;

/**
 * One Question of the thread: asks it, follows its stream, and judges the program once the stream has
 * closed (never before: a program that is still arriving always has gaps). A program the parser rejects is asked
 * again once, with its errors; if the repair is rejected too, the phase is `fallback`.
 */
export class Turn {
	phase = $state<Phase>('idle');
	/** The Question as asked, which a repair repeats. */
	text = $state('');
	/** The program received so far; empty while a repair is under way. */
	program = $state('');
	/** The rank in the queue, 1 being next; 0 once answering. */
	position = $state(0);
	message = $state('');
	/** True while the first program is rejected and its repair is on its way. */
	repairing = $state(false);

	readonly busy = $derived(!FINAL.has(this.phase));
	/** True until the stream has closed: the Renderer must treat the program as unfinished. */
	readonly streaming = $derived(this.busy);

	readonly #fetch: typeof fetch | undefined;
	readonly #open: (url: string) => QuestionStream;
	#run = 0;
	#id: string | undefined;
	#stream: QuestionStream | undefined;

	constructor(fetchFunc?: typeof fetch, open?: (url: string) => QuestionStream) {
		this.#fetch = fetchFunc;
		this.#open = open ?? ((url) => new EventSource(url));
	}

	get #request() {
		return this.#fetch ?? fetch;
	}

	/** Asks the Question (already trimmed and not blank). */
	async start(asked: string): Promise<void> {
		this.text = asked;
		this.phase = 'queued';
		await this.#submit({ text: asked }, false);
	}

	/** Stops the Question that is queued or answering. */
	async cancel(): Promise<void> {
		if (!this.busy) return;
		const id = this.#id;
		this.end();
		this.repairing = false;
		this.program = '';
		this.phase = 'cancelled';
		this.message = 'Cancelled.';
		if (id) await this.#delete(id);
	}

	/** Stops following whatever is under way and makes a late answer to it count for nothing. */
	end() {
		this.#run++;
		this.#stream?.close();
		this.#stream = undefined;
		this.#id = undefined;
	}

	async #delete(id: string) {
		try {
			await api.request(this.#request, 'DELETE', `explore/questions/${encodeURIComponent(id)}`);
		} catch {
			// the Question ends by itself
		}
	}

	async #submit(body: { text: string; repairOf?: string; errors?: string[] }, isRepair: boolean) {
		const run = this.#run;
		let res: Response;
		try {
			res = await api.request(this.#request, 'POST', 'explore/questions', body);
		} catch {
			if (run === this.#run) this.#stop(isRepair, 'The assistant could not be reached.');
			return;
		}
		if (run !== this.#run) {
			// cancelled while the request was under way: do not leave the Question running
			if (res.ok) {
				const late: QuestionResource = await res.json().catch(() => undefined);
				if (late?.id) await this.#delete(late.id);
			}
			return;
		}
		if (!res.ok) {
			this.#stop(isRepair, refusal(res));
			return;
		}
		const question: QuestionResource = await res.json();
		this.#id = question.id;
		this.#apply(question, isRepair, 0);
	}

	/** A Question that could not be asked: a repair that cannot be asked falls back to the text. */
	#stop(isRepair: boolean, message: string) {
		this.repairing = false;
		if (isRepair) {
			this.#fallback();
			return;
		}
		this.phase = 'refused';
		this.message = message;
	}

	#fallback() {
		this.repairing = false;
		this.program = '';
		this.phase = 'fallback';
		this.message = 'The assistant’s answer could not be shown. Try asking in other words.';
	}

	#apply(question: QuestionResource, isRepair: boolean, reconnects: number) {
		switch (question.state) {
			case 'queued':
				this.phase = 'queued';
				this.position = question.position ?? 1;
				this.#follow(question.id, isRepair, reconnects);
				break;
			case 'answering':
				this.phase = 'answering';
				this.position = 0;
				this.#follow(question.id, isRepair, reconnects);
				break;
			case 'answered':
				this.#finish(question.program ?? '', isRepair);
				break;
			case 'failed':
				this.#fail(question.message, isRepair);
				break;
			case 'cancelled':
				this.repairing = false;
				this.phase = 'cancelled';
				this.message = 'Cancelled.';
				break;
		}
	}

	#fail(message: string | undefined, isRepair: boolean) {
		this.repairing = false;
		if (isRepair) {
			this.#fallback();
			return;
		}
		this.phase = 'failed';
		this.message = message || 'The assistant could not answer.';
	}

	#follow(id: string, isRepair: boolean, reconnects: number) {
		const run = this.#run;
		const source = this.#open(`/api/explore/questions/${encodeURIComponent(id)}/events`);
		this.#stream = source;
		const mine = () => run === this.#run && this.#stream === source;
		const data = (event: MessageEvent): { text?: string; position?: number } => {
			try {
				return JSON.parse(event.data) ?? {};
			} catch {
				return {};
			}
		};
		const close = () => {
			source.close();
			if (this.#stream === source) this.#stream = undefined;
		};

		source.addEventListener('progress', (event) => {
			if (!mine()) return;
			const { position } = data(event);
			this.position = position ?? 0;
			this.phase = this.position > 0 ? 'queued' : 'answering';
		});
		source.addEventListener('text', (event) => {
			if (!mine()) return;
			this.phase = 'answering';
			this.position = 0;
			// while a repair is under way, its program is not shown until it is judged
			this.program += data(event).text ?? '';
		});
		source.addEventListener('answered', (event) => {
			if (!mine()) return;
			close();
			this.#finish(data(event).text ?? this.program, isRepair);
		});
		source.addEventListener('failed', (event) => {
			if (!mine()) return;
			close();
			this.#fail(data(event).text, isRepair);
		});
		source.addEventListener('cancelled', () => {
			if (!mine()) return;
			close();
			this.repairing = false;
			this.phase = 'cancelled';
			this.message = 'Cancelled.';
		});
		source.onerror = () => {
			if (!mine()) return;
			// the browser would reconnect on its own and the stream would start again: read the Question instead
			close();
			void this.#recover(id, isRepair, reconnects, run);
		};
	}

	async #recover(id: string, isRepair: boolean, reconnects: number, run: number) {
		let question: QuestionResource | undefined;
		try {
			const res = await api.request(
				this.#request,
				'GET',
				`explore/questions/${encodeURIComponent(id)}`
			);
			if (res.ok) question = await res.json();
		} catch {
			// handled below
		}
		if (run !== this.#run) return;
		if (!question || (reconnects >= RECONNECTS && !isEnded(question))) {
			this.#fail('The connection to the assistant was lost.', isRepair);
			return;
		}
		this.#apply(question, isRepair, reconnects + 1);
	}

	/** The stream has closed with a whole program: only now is it judged. */
	#finish(program: string, isRepair: boolean) {
		const verdict = judge(program);
		if (verdict.valid) {
			this.program = program;
			this.repairing = false;
			this.phase = 'answered';
			return;
		}
		if (isRepair || !this.#id) {
			this.#fallback();
			return;
		}
		// one repair, shown as the same answer arriving again
		this.repairing = true;
		this.program = '';
		this.position = 0;
		this.phase = 'answering';
		void this.#submit({ text: this.text, repairOf: this.#id, errors: verdict.errors }, true);
	}
}

function isEnded(question: QuestionResource) {
	return question.state !== 'queued' && question.state !== 'answering';
}

function refusal(res: Response): string {
	switch (res.status) {
		case 429: {
			const seconds = Number(res.headers.get('Retry-After'));
			return Number.isFinite(seconds) && seconds > 0
				? `You have asked too often: try again in ${seconds} s.`
				: 'You have asked too often: try again in a moment.';
		}
		case 503:
			return 'The assistant is not available right now. The dashboards still work.';
		case 401:
			return 'You need to log in again.';
		case 400:
			return 'That Question cannot be asked: it is empty or longer than 500 characters.';
		default:
			return `The assistant refused the Question (${res.status}).`;
	}
}

/**
 * The assistant of the Explore page: a thread of turns, one per Question. Each Turn is asked on its own: no earlier
 * turn reaches the server, so the thread is display only.
 */
export class Assistant {
	/** `undefined` until probed: true when the server takes Questions. */
	available = $state<boolean | undefined>(undefined);
	turns = $state<Turn[]>([]);

	/** True while the last Question is under way: one at a time. */
	get busy(): boolean {
		return this.turns.at(-1)?.busy ?? false;
	}

	readonly #fetch: typeof fetch | undefined;
	readonly #open: ((url: string) => QuestionStream) | undefined;

	constructor(fetchFunc?: typeof fetch, open?: (url: string) => QuestionStream) {
		this.#fetch = fetchFunc;
		this.#open = open;
	}

	/**
	 * Finds out whether the assistant is on. There is no capabilities endpoint, so it posts a blank Question: the server
	 * validates before it queues or counts anything, so a blank text is 400 when the assistant is on and 404 when it is
	 * not (and 503 when the store is down, which is on but unavailable).
	 */
	async probe(): Promise<void> {
		try {
			const res = await api.request(this.#fetch ?? fetch, 'POST', 'explore/questions', {
				text: ''
			});
			this.available = res.status === 400 || res.status === 503;
		} catch {
			// not known: the box stays hidden
		}
	}

	/** Asks a Question as a new turn; ignored when blank or while the last turn is under way. */
	async ask(text: string): Promise<void> {
		const asked = text.trim();
		if (asked === '' || this.busy) return;
		this.turns.push(new Turn(this.#fetch, this.#open));
		while (this.turns.length > MAX_TURNS) this.turns.shift()?.end();
		// read back through the proxy so that what the turn changes is seen by whoever renders the thread
		await this.turns[this.turns.length - 1].start(asked);
	}

	/** Stops the turn that is queued or answering. */
	async cancel(): Promise<void> {
		await this.turns.at(-1)?.cancel();
	}

	/** Ends every turn and forgets the thread. */
	clear() {
		for (const turn of this.turns) turn.end();
		this.turns = [];
	}
}

/** The browser's assistant. */
export const assistant = new Assistant();
