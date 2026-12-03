import * as api from './api.js';

/** How the sources of found values are named to a reader. */
const SOURCE_NAMES: Record<string, string> = {
	musicbrainz: 'MusicBrainz',
	thesession: 'thesession.org',
	irishtune: 'irishtune.info',
	wikipedia: 'Wikipedia',
	'declared-bands': 'a declared band'
};

/** The name of a source as a reader knows it; an unknown id is shown as it is. */
export function sourceName(id: string): string {
	return SOURCE_NAMES[id] ?? id;
}

/**
 * The mark of a value that a source found, "found by MusicBrainz"; null for a declared value, for one with no source
 * and for a generated one, which has its own mark.
 */
export function foundBy(source?: string | null): string | null {
	if (!source || source === 'declared' || source === 'generated') return null;
	return `found by ${sourceName(source)}`;
}

/** The server refused a search of the net; `status` is its HTTP status. */
export class EnrichmentError extends Error {
	constructor(readonly status: number) {
		super(enrichmentMessage(status));
	}
}

export function enrichmentMessage(status: number): string {
	switch (status) {
		case 401:
			return 'Log in to search the net.';
		case 404:
			return 'This no longer exists.';
		case 409:
			return 'A search for this is already running, or it lacks what a search needs.';
		default:
			return 'The search could not be made. Try again in a moment.';
	}
}

/** What `POST /api/albums/{id}/enrich` answers. */
export interface AlbumSummary {
	tracksFound: number;
	tracksAdded: number;
	tunesAdded: number;
	/** `releaseDate` and `cover`. */
	filled: string[];
	sources: string[];
	unreachable: string[];
}

/** What `POST /api/artists/{id}/enrich` and `/tunes/{id}/enrich` answer besides the entity. */
export interface Found {
	/** The details this run filled. */
	filled: string[];
	/** Who found what, by detail, when the server says. */
	sources?: Record<string, string>;
	unreachable: string[];
}

/** Asks the sources now for what the entity lacks; `kind` is the path segment: albums, artists or tunes. */
export async function enrich<T>(
	fetchFunc: typeof fetch,
	kind: 'albums' | 'artists' | 'tunes' | 'tracks',
	id: string
): Promise<T> {
	const res = await api.request(fetchFunc, 'POST', `${kind}/${encodeURIComponent(id)}/enrich`);
	if (!res.ok) throw new EnrichmentError(res.status);
	return res.status === 202 ? (undefined as T) : res.json();
}

const DETAIL_NAMES: Record<string, string> = {
	releaseDate: 'release date',
	cover: 'cover',
	activeSince: 'active since',
	abc: 'transcription'
};

/** A detail as a reader names it: "releaseDate" is "release date". */
export function detailName(detail: string): string {
	return DETAIL_NAMES[detail] ?? detail;
}

const plural = (n: number, word: string) => `${n} ${word}${n === 1 ? '' : 's'}`;

/** "thesession.org could not be reached." for each source that did not answer; empty when all did. */
export function unreachableMessage(unreachable: string[]): string {
	if (unreachable.length === 0) return '';
	const names = unreachable.map(sourceName);
	const list = names.length > 1 ? `${names.slice(0, -1).join(', ')} and ${names.at(-1)}` : names[0];
	return `${list} could not be reached.`;
}

/** Puts what was found and what was unreachable in one sentence each; "Nothing found." when there is neither. */
function sentence(found: string[], unreachable: string[], already?: string): string {
	const parts = [
		found.length > 0 ? `Found: ${found.join(', ')}.` : (already ?? 'Nothing found.'),
		unreachableMessage(unreachable)
	];
	return parts.filter(Boolean).join(' ');
}

/** What a search of the net found for an Album. */
export function albumMessage(summary: AlbumSummary): string {
	const found = [
		summary.tracksAdded > 0
			? summary.tracksFound > summary.tracksAdded
				? `${plural(summary.tracksFound, 'track')} (${summary.tracksAdded} new)`
				: plural(summary.tracksAdded, 'track')
			: '',
		summary.tunesAdded > 0 ? plural(summary.tunesAdded, 'tune') : '',
		...summary.filled.map(detailName)
	].filter(Boolean);
	return sentence(
		found,
		summary.unreachable,
		summary.tracksFound > 0 ? 'Nothing new: the album has the tracks found.' : undefined
	);
}

/** What a search of the net found for an Artist or a Tune, by what it filled. */
export function foundMessage(result: Found): string {
	return sentence(result.filled.map(detailName), result.unreachable);
}
