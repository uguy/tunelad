import ArtistService, { type Artist, type ArtistChip, type ArtistSort } from './artists.js';
import { live as liveState, type LiveState } from './live.svelte.js';
import { refreshOnLive } from './liveRefresh.js';
import { PagedList } from './paging.svelte.js';

/**
 * The Artists the Artists page shows, a page at a time and kept fresh by live events. The server applies the chip,
 * the name and instrument words and the sort: changing any of them starts the list over.
 */
export class ArtistListState {
	/** The loaded pages of the Artists. */
	readonly list: PagedList<Artist>;
	chip = $state<ArtistChip>('all');
	name = $state('');
	instrument = $state('');
	sort = $state<ArtistSort>('tracks');

	readonly #live: Pick<LiveState, 'on' | 'onReconnect'>;

	constructor(
		service = new ArtistService(),
		live: Pick<LiveState, 'on' | 'onReconnect'> = liveState
	) {
		this.list = new PagedList((after) =>
			service.list(
				{ chip: this.chip, name: this.name, instrument: this.instrument, sort: this.sort },
				after
			)
		);
		this.#live = live;
	}

	/** Whether a chip or words narrow the list. */
	get filtering() {
		return this.chip !== 'all' || this.name.trim() !== '' || this.instrument.trim() !== '';
	}

	/** Reads the first page again, for the current chip, words and sort. */
	async load() {
		await this.list.reset();
	}

	/** Rereads the loaded pages when an Artist changes, and when events may have been missed. Returns the stop function. */
	follow(): () => void {
		return refreshOnLive(this.#live, ['artist.changed'], () => void this.list.reload());
	}

	/** Back to every Artist, most Tracks first. */
	clearFilters() {
		this.chip = 'all';
		this.name = '';
		this.instrument = '';
	}
}

/** The browser's Artists list. */
export const artistList = new ArtistListState();
