/** One page of a cursor-paged list, as the API answers it: `nextCursor` is null on the last page. */
export interface Page<T> {
	items: T[];
	nextCursor: string | null;
}

/**
 * A list loaded a page at a time. `fetchPage` gets the cursor of the page to read (null for the first). Shared by the
 * pages that scroll infinitely, with `InfiniteScroll` as the view.
 *
 * `status` is 'error' when the latest request failed; what is loaded stays, and `loadMore` retries.
 */
export class PagedList<T> {
	items = $state.raw<T[]>([]);
	status = $state<'loading' | 'ready' | 'error'>('loading');
	/** A request is under way: no other starts meanwhile. */
	busy = $state(false);

	private nextCursor = $state<string | null>(null);
	private pages = 0;
	/** Bumped by `reset` and `reload`, so that the answers of requests they overtook are ignored. */
	private generation = 0;

	constructor(private readonly fetchPage: (after: string | null) => Promise<Page<T>>) {}

	/** Whether pages remain to be loaded. */
	get hasMore(): boolean {
		return this.nextCursor !== null;
	}

	/**
	 * Reads the first page again and drops the rest: for another search or filter. What was loaded stays on show until
	 * the first page arrives, so the list does not flash empty.
	 */
	async reset(): Promise<void> {
		const generation = ++this.generation;
		this.status = 'loading';
		this.busy = true;
		try {
			const page = await this.fetchPage(null);
			if (generation !== this.generation) return;
			this.items = page.items;
			this.nextCursor = page.nextCursor;
			this.pages = 1;
			this.status = 'ready';
		} catch {
			if (generation === this.generation) {
				this.items = [];
				this.nextCursor = null;
				this.pages = 0;
				this.status = 'error';
			}
		} finally {
			if (generation === this.generation) this.busy = false;
		}
	}

	/** Forgets everything loaded and ignores the requests under way: for when the list no longer applies. */
	clear(): void {
		this.generation++;
		this.items = [];
		this.nextCursor = null;
		this.pages = 0;
		this.status = 'loading';
		this.busy = false;
	}

	/** Appends the next page. Does nothing on the last page or while a request is under way. */
	async loadMore(): Promise<void> {
		if (this.busy || this.nextCursor === null) return;
		const generation = this.generation;
		this.busy = true;
		try {
			const page = await this.fetchPage(this.nextCursor);
			if (generation !== this.generation) return;
			this.items = [...this.items, ...page.items];
			this.nextCursor = page.nextCursor;
			this.pages++;
			this.status = 'ready';
		} catch {
			if (generation === this.generation) this.status = 'error';
		} finally {
			if (generation === this.generation) this.busy = false;
		}
	}

	/**
	 * Reads again the pages that are loaded, then swaps them in at once: the list keeps its place, since nothing is
	 * emptied in between. For a live update.
	 */
	async reload(): Promise<void> {
		const generation = ++this.generation;
		this.busy = true;
		try {
			const items: T[] = [];
			let cursor: string | null = null;
			let pages = 0;
			do {
				const page: Page<T> = await this.fetchPage(cursor);
				if (generation !== this.generation) return;
				items.push(...page.items);
				cursor = page.nextCursor;
				pages++;
			} while (cursor !== null && pages < Math.max(this.pages, 1));
			this.items = items;
			this.nextCursor = cursor;
			this.pages = pages;
			this.status = 'ready';
		} catch {
			if (generation === this.generation) this.status = 'error';
		} finally {
			if (generation === this.generation) this.busy = false;
		}
	}
}
