/** What the header's search field searches, which depends on the page. */
export type SearchTarget = {
	/** `tracks` is submitted and shown on the Tracks page; the others filter the list of the page as they are typed. */
	scope: 'tracks' | 'tunes' | 'albums' | 'artists';
	label: string;
	placeholder: string;
};

const TARGETS: Record<string, SearchTarget> = {
	'/tunes': { scope: 'tunes', label: 'Search', placeholder: 'Search tunes…' },
	'/albums': { scope: 'albums', label: 'Filter by title or artist', placeholder: 'Filter albums…' },
	'/artists': { scope: 'artists', label: 'Filter by name', placeholder: 'Filter artists…' }
};

const TRACKS: SearchTarget = {
	scope: 'tracks',
	label: 'Find tracks',
	placeholder: 'Search tracks…'
};

/** Pages with nothing to search by text have no field. */
const NO_SEARCH = new Set(['/sets']);

/** The target of the search field on a page; null when the page has none. */
export function searchTarget(pathname: string): SearchTarget | null {
	const path = pathname.length > 1 ? pathname.replace(/\/$/, '') : pathname;
	if (NO_SEARCH.has(path)) return null;
	return TARGETS[path] ?? TRACKS;
}

/** The text of the live filters (Tunes, Albums, Artists); the page filtering by it empties it when it goes. */
class PageSearch {
	text = $state('');
}

export const pageSearch = new PageSearch();
