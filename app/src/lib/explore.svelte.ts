import * as api from './api.js';

/** A figure or a name in a row of a Dashboard. */
export type Cell = string | number | boolean | null;

/** A row of figures; `href` is the path of the Tune, Set or Artist it stands for. */
export interface Row {
	cells: Cell[];
	href?: string;
}

/** The data a component shows, already resolved by the server. */
export interface Table {
	columns: string[];
	rows: Row[];
}

/** One component of a layout, from the fixed component library. */
export interface LayoutNode {
	type: string;
	props: Record<string, unknown>;
	children: LayoutNode[];
}

export interface DashboardSummary {
	id: string;
	title: string;
	description: string;
}

export interface Dashboard extends DashboardSummary {
	layout: LayoutNode;
}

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
