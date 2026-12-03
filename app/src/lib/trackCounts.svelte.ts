import { SvelteSet } from 'svelte/reactivity';

/**
 * The numbers of Tracks of the Tunes or Sets on screen. `load` asks only for the ids not known yet (the next page),
 * or for all of them after `invalidate` (a live refresh). A failed call leaves what is known, so a row shows nothing.
 */
export class TrackCounts {
	counts = $state.raw<Record<string, number>>({});
	private stale = false;
	/** The ids a call is under way for, so that a page loaded meanwhile does not ask for them again. */
	private asking = new SvelteSet<string>();

	constructor(
		private readonly fetchCounts: (ids: string[]) => Promise<Record<string, number> | null>
	) {}

	/** Whether any count is known. */
	get any(): boolean {
		return Object.keys(this.counts).length > 0;
	}

	/** Marks every count as possibly out of date: the next `load` asks for all the ids again. */
	invalidate(): void {
		this.stale = true;
	}

	async load(ids: string[]): Promise<void> {
		const known = this.counts;
		const wanted = this.stale ? ids : ids.filter((id) => !(id in known) && !this.asking.has(id));
		this.stale = false;
		if (wanted.length === 0) return;
		wanted.forEach((id) => this.asking.add(id));
		try {
			const found = await this.fetchCounts(wanted);
			if (found) this.counts = { ...this.counts, ...found };
		} finally {
			wanted.forEach((id) => this.asking.delete(id));
		}
	}
}
