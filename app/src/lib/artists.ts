import { request } from './api.js';
import type { Page } from './paging.svelte.js';
import type { Album } from './albums.svelte.js';
import type { Track } from '../routes/tracks/Tracks.js';

/** What an Artist is; absent while it is not classified. */
export type ArtistKind = 'musician' | 'band';

/** An Artist named by id. */
export interface ArtistRef {
	id: string;
	name: string;
	/** The years of a membership, when known; set on the members of a Band and on the bands of a Musician. */
	from?: number | null;
	until?: number | null;
}

/** A Tune an Artist plays, with the number of the Artist's Tracks it is performed on. */
export interface TopTune {
	id: string;
	name: string;
	danceType?: string | null;
	trackCount: number;
}

/** An Artist as the API returns it: a band lists its members, a musician its bands. */
export interface Artist extends ArtistRef {
	kind?: ArtistKind | null;
	members: ArtistRef[];
	bands: ArtistRef[];
	/** The details and counts, as `GET /api/artists` and `GET /api/artists/{id}` give them. */
	origin?: string | null;
	activeSince?: number | null;
	instruments?: string[];
	bio?: string | null;
	bioUrl?: string | null;
	website?: string | null;
	photoUrl?: string | null;
	/** The source of each detail that has a value: `declared`, or the id of the source that found it. */
	detailSources?: Record<string, string>;
	trackCount?: number;
	albumCount?: number;
	tuneCount?: number;
	/** The share of kind, instruments, origin, active since and bio that are set, from 0 to 1. */
	completeness?: number;
	/** The Tunes played in most Tracks, most first; only when the Artist is fetched by id. */
	topTunes?: TopTune[];
}

/** The chips of the Artists page. */
export type ArtistChip = 'all' | 'band' | 'musician' | 'none' | 'needsInfo';

export type ArtistSort = 'tracks' | 'albums' | 'tunes' | 'name';

export interface ArtistQuery {
	chip: ArtistChip;
	name: string;
	instrument: string;
	sort: ArtistSort;
}

/** An Artist with less than this share of its details known counts as "Needs info". */
export const NEEDS_INFO_BELOW = 0.5;

/** Whether little is known of the Artist: the profile bar is under half. */
export function needsInfo(artist: Pick<Artist, 'completeness'>): boolean {
	return (artist.completeness ?? 0) < NEEDS_INFO_BELOW;
}

/** The profile bar's share as a whole percentage. */
export function profilePercent(artist: Pick<Artist, 'completeness'>): number {
	return Math.round(Math.min(1, Math.max(0, artist.completeness ?? 0)) * 100);
}

/** The letters of the avatar of an Artist without a photo: the first letters of its first two words. */
export function initials(name: string): string {
	const words = name.split(/\s+/).filter(Boolean);
	return words
		.slice(0, 2)
		.map((word) => Array.from(word)[0].toUpperCase())
		.join('');
}

/** The years of a membership: "2003 – 2008", "from 2003", "until 2008"; empty when none is known. */
export function formatYears(from?: number | null, until?: number | null): string {
	if (from && until) return `${from} – ${until}`;
	if (from) return `from ${from}`;
	if (until) return `until ${until}`;
	return '';
}

/** The query string of `GET /api/artists` for the filters; empty ones are left out. */
export function artistListParams(query: ArtistQuery, after: string | null = null): URLSearchParams {
	const params = new URLSearchParams();
	if (query.name.trim()) params.set('q', query.name.trim());
	if (query.instrument.trim()) params.set('instrument', query.instrument.trim());
	if (query.chip === 'needsInfo') params.set('needsInfo', 'true');
	else if (query.chip !== 'all') params.set('kind', query.chip);
	if (query.sort !== 'tracks') params.set('sort', query.sort);
	if (after) params.set('after', after);
	return params;
}

/** The Artist of a Performance, as far as the Performance says. */
export interface PerformanceArtist {
	artistId?: string | null;
	artist?: string | null;
	artistKind?: ArtistKind | null;
}

/** The distinct Artists of the Performances, in order of first appearance; Performances without an Artist are skipped. */
export function distinctArtists(
	performances: PerformanceArtist[]
): (ArtistRef & { kind: ArtistKind | null })[] {
	const seen = new Map<string, ArtistRef & { kind: ArtistKind | null }>();
	for (const p of performances) {
		if (p.artistId && !seen.has(p.artistId)) {
			seen.set(p.artistId, { id: p.artistId, name: p.artist ?? '', kind: p.artistKind ?? null });
		}
	}
	return [...seen.values()];
}

/** Splits the members field, one name per line or separated by semicolons, dropping blanks. */
export function parseMembers(text: string): string[] {
	return text
		.split(/[\n;]/)
		.map((name) => name.trim())
		.filter((name) => name !== '');
}

/** The server refused a request about artists; `status` is its HTTP status. */
export class ArtistError extends Error {
	constructor(readonly status: number) {
		super(artistErrorMessage(status));
	}
}

export function artistErrorMessage(status: number): string {
	switch (status) {
		case 400:
			return 'A band cannot be its own member.';
		case 401:
			return 'Log in to edit artists.';
		case 404:
			return 'This artist no longer exists.';
		case 409:
			return 'A band with members cannot become a musician, and a band cannot be a member of a band.';
		default:
			return `The server refused the request (${status}).`;
	}
}

export default class ArtistService {
	constructor(
		private readonly fetch: typeof globalThis.fetch = globalThis.fetch.bind(globalThis)
	) {}

	async get(id: string): Promise<Artist> {
		return this.#json(await request(this.fetch, 'GET', `artists/${encodeURIComponent(id)}`));
	}

	/** A page of Artists for the filters and sort; `after` is the `nextCursor` of the previous page of the same query. */
	async list(query: ArtistQuery, after: string | null = null): Promise<Page<Artist>> {
		const params = artistListParams(query, after).toString();
		const res = await request(this.fetch, 'GET', params ? `artists?${params}` : 'artists');
		if (!res.ok) throw new ArtistError(res.status);
		return res.json();
	}

	/** The Artist's Albums, newest first. */
	async albums(id: string): Promise<Album[]> {
		const res = await request(this.fetch, 'GET', `artists/${encodeURIComponent(id)}/albums`);
		if (!res.ok) throw new ArtistError(res.status);
		return res.json();
	}

	/** A page of the Artist's Tracks, most recent first, each with its Performances. */
	async tracks(id: string, after: string | null = null, limit = 50): Promise<Page<Track>> {
		const params = new URLSearchParams({ limit: String(limit) });
		if (after) params.set('after', after);
		const res = await request(
			this.fetch,
			'GET',
			`artists/${encodeURIComponent(id)}/tracks?${params}`
		);
		if (!res.ok) throw new ArtistError(res.status);
		return res.json();
	}

	async setKind(id: string, kind: ArtistKind | null): Promise<Artist> {
		return this.#json(
			await request(this.fetch, 'PUT', `artists/${encodeURIComponent(id)}`, { kind })
		);
	}

	async setMembers(id: string, members: string[]): Promise<Artist> {
		return this.#json(
			await request(this.fetch, 'PUT', `artists/${encodeURIComponent(id)}/members`, { members })
		);
	}

	/** The names of the Artists whose name contains the words, most tracks first; empty when they cannot be had. */
	async suggest(words: string, limit = 8): Promise<string[]> {
		try {
			const params = new URLSearchParams({ q: words.trim(), limit: String(limit) });
			const res = await request(this.fetch, 'GET', `artists?${params}`);
			if (!res.ok) return [];
			const page: { items: { name: string }[] } = await res.json();
			return page.items.map((artist) => artist.name);
		} catch {
			return [];
		}
	}

	async #json(res: Response): Promise<Artist> {
		if (!res.ok) throw new ArtistError(res.status);
		return res.json();
	}
}

/** The tracks in a random order (Fisher-Yates), leaving the given list as it is. `random` is injectable for tests. */
export function shuffled<T>(items: readonly T[], random: () => number = Math.random): T[] {
	const copy = [...items];
	for (let i = copy.length - 1; i > 0; i--) {
		const j = Math.floor(random() * (i + 1));
		[copy[i], copy[j]] = [copy[j], copy[i]];
	}
	return copy;
}
