import { SvelteURLSearchParams } from 'svelte/reactivity';
import * as api from './api.js';
import toolsFile from '../../../server/src/main/resources/explore/tools.json';

export interface DashboardSummary {
	id: string;
	title: string;
	description: string;
}

/** A Dashboard is an OpenUI Lang program: its figures come from the queries it names, run in the browser. */
export interface Dashboard extends DashboardSummary {
	program: string;
}

/** The query functions of a Renderer's `toolProvider`, keyed by the tool names of tools.json. */
export type QueryTools = Record<string, (args: Record<string, unknown>) => Promise<unknown[]>>;

/**
 * Whether Explore is switched on for this server, and the calls to it. The feature is opt-in: the server answers 404
 * to everything under `/api/explore` when it is off, which is not an error to show but a reason to hide the link.
 */
export class ExploreState {
	/** `undefined` until the server has answered: true when the Dashboards can be listed, false on 404 or 401. */
	available = $state<boolean | undefined>(undefined);

	readonly #fetch: typeof fetch | undefined;

	constructor(fetchFunc?: typeof fetch) {
		this.#fetch = fetchFunc;
	}

	get #request() {
		return this.#fetch ?? fetch;
	}

	/** The Dashboards, in the server's order. Throws when the server fails, and says that Explore is off on 404. */
	async list(): Promise<DashboardSummary[]> {
		const res = await api.request(this.#request, 'GET', 'explore/dashboards');
		if (res.status === 404 || res.status === 401) {
			this.available = false;
			return [];
		}
		if (!res.ok) throw new Error(String(res.status));
		const items: DashboardSummary[] = await res.json();
		this.available = true;
		return items;
	}

	/** The Dashboard with its data, or null when there is none of that id. */
	async dashboard(id: string): Promise<Dashboard | null> {
		const res = await api.request(
			this.#request,
			'GET',
			`explore/dashboards/${encodeURIComponent(id)}`
		);
		if (res.status === 404) return null;
		if (!res.ok) throw new Error(String(res.status));
		return res.json();
	}

	/**
	 * A `toolProvider` for the Renderer: one function per query of tools.json, each reading the rows from the server
	 * with the Account's session. A failure throws an Error whose message is fit to show.
	 */
	toolProvider(): QueryTools {
		const tools: QueryTools = {};
		for (const { name } of toolsFile as { name: string }[]) {
			tools[name] = async (args) => {
				const params = new SvelteURLSearchParams();
				for (const [key, value] of Object.entries(args ?? {})) {
					if (value === null || value === undefined) continue;
					params.set(key, String(value));
				}
				const query = params.size > 0 ? `?${params}` : '';
				let res: Response;
				try {
					res = await api.request(
						this.#request,
						'GET',
						`explore/queries/${encodeURIComponent(name)}${query}`
					);
				} catch {
					throw new Error('The server could not be reached.');
				}
				if (res.ok) return res.json();
				throw new Error(queryFailure(res));
			};
		}
		return tools;
	}

	/** Finds out whether Explore is on, quietly: a failure leaves the answer as it was. */
	async check(): Promise<void> {
		try {
			await this.list();
		} catch {
			// not known: the link stays as it is
		}
	}

	/** Forgets the answer, as when the user logs out. */
	clear() {
		this.available = undefined;
	}
}

/** The browser's Explore. */
export const explore = new ExploreState();

function queryFailure(res: Response): string {
	switch (res.status) {
		case 429: {
			const seconds = Number(res.headers.get('Retry-After'));
			return Number.isFinite(seconds) && seconds > 0
				? `Too many requests: retry after ${seconds} s.`
				: 'Too many requests: retry in a moment.';
		}
		case 401:
			return 'You need to log in again.';
		case 404:
			return 'This query does not exist.';
		case 400:
			return 'The query was refused: an argument is not valid.';
		default:
			return `The server failed (${res.status}).`;
	}
}
