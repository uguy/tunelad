/**
 * The Tracks selected in a list. Ids are kept in the order they were picked; `inOrder` gives them in the list's order.
 * A shift-click selects the range from the last row picked.
 */
export class Selection {
	/** The selected ids. Raw: replaced, never mutated. */
	ids = $state.raw<string[]>([]);
	/** The row the next range starts from. */
	#anchor: string | null = null;

	get count() {
		return this.ids.length;
	}

	has(id: string) {
		return this.ids.includes(id);
	}

	/**
	 * Picks or drops a row. With `range` and a row picked before, every row from that one to this one (in `order`, the
	 * list's ids) is selected instead.
	 */
	toggle(id: string, order: string[], range = false) {
		const from = this.#anchor === null ? -1 : order.indexOf(this.#anchor);
		const to = order.indexOf(id);
		if (range && from >= 0 && to >= 0) {
			const [first, last] = from < to ? [from, to] : [to, from];
			const added = order.slice(first, last + 1).filter((other) => !this.has(other));
			this.ids = [...this.ids, ...added];
		} else if (this.has(id)) {
			this.ids = this.ids.filter((other) => other !== id);
		} else {
			this.ids = [...this.ids, id];
		}
		this.#anchor = id;
	}

	/** The selected ids in the list's order; ids the list no longer holds are left out. */
	inOrder(order: string[]) {
		return order.filter((id) => this.has(id));
	}

	/** Drops what the list no longer shows (deleted, or filtered out). */
	prune(order: string[]) {
		if (this.ids.some((id) => !order.includes(id))) {
			this.ids = this.ids.filter((id) => order.includes(id));
		}
	}

	clear() {
		this.ids = [];
		this.#anchor = null;
	}
}

/** The Tracks selected on the Tracks page, which outlives it: the Album editor offers them to add. */
export const trackSelection = new Selection();
