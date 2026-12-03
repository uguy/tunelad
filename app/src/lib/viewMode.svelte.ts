/** How the lists show their rows: `list` (two lines, artwork) or `compact` (one line, a *Tunes* column). */
export type ViewChoice = 'list' | 'compact';

const STORAGE_KEY = 'tunelad.view';

/** Below this width (CSS pixels) Compact behaves as List: one line has no room for its columns. */
export const COMPACT_MIN_WIDTH = 640;

/**
 * The List / Compact choice of the lists, remembered by the browser. The choice is kept as made; `compact` says what
 * is shown, which is List on a phone whatever the choice.
 */
export class ViewMode {
	choice = $state<ViewChoice>('list');
	/** Whether the viewport is wide enough for Compact. */
	wide = $state(true);
	readonly #storage: Pick<Storage, 'getItem' | 'setItem'> | undefined;

	/** `storage` and `media` default to the browser's local storage and a `min-width` media query. */
	constructor(
		storage: Pick<Storage, 'getItem' | 'setItem'> | undefined = typeof window === 'undefined'
			? undefined
			: safeStorage(),
		media: MediaQueryList | undefined = typeof window === 'undefined' || !window.matchMedia
			? undefined
			: window.matchMedia(`(min-width: ${COMPACT_MIN_WIDTH}px)`)
	) {
		this.#storage = storage;
		try {
			const saved = this.#storage?.getItem(STORAGE_KEY);
			if (saved === 'list' || saved === 'compact') this.choice = saved;
		} catch {
			// Nothing usable saved: the default stays
		}
		if (media) {
			this.wide = media.matches;
			media.addEventListener('change', (event) => (this.wide = event.matches));
		}
	}

	/** Whether rows are shown as Compact now. */
	get compact() {
		return this.choice === 'compact' && this.wide;
	}

	set(choice: ViewChoice) {
		this.choice = choice;
		try {
			this.#storage?.setItem(STORAGE_KEY, choice);
		} catch {
			// Storage full or disabled: the choice only lasts for this visit
		}
	}
}

function safeStorage(): Storage | undefined {
	try {
		return window.localStorage;
	} catch {
		return undefined;
	}
}

/** The choice shared by the lists. */
export const viewMode = new ViewMode();
