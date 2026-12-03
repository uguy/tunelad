import * as api from './api.js';
import { enrich, type AlbumSummary } from './enrichment.js';
import { PagedList, type Page } from './paging.svelte.js';
import { live as liveState, type LiveState } from './live.svelte.js';
import { refreshOnLive } from './liveRefresh.js';
import { player as appPlayer, type PlayerState, type PlayerTrack } from './player.svelte.js';
import type { Track } from '../routes/tracks/Tracks.js';

/** An album as the API returns it: its tracks come only when it is fetched by id. */
export interface Album {
	id: string;
	title: string;
	artist: string;
	artistId?: string | null;
	coverUrl?: string | null;
	/** An ISO date, absent when unknown. */
	releaseDate?: string | null;
	/** Where the cover came from: `declared` when an Account set it, else the source that found it. */
	coverSource?: string | null;
	/** Where the release date came from: `declared` when an Account set it, else the source that found it. */
	releaseDateSource?: string | null;
	/** What the Album is about, absent when there is no description. */
	description?: string | null;
	/** How many tracks it holds, Catalogue Tracks included; set in a list. */
	trackCount?: number;
	/** How many of them have audio; set in a list. */
	playableTrackCount?: number;
	/** The sum of the Tracks' durations in seconds, absent when none is known. */
	durationSeconds?: number | null;
	/** In album order, Catalogue Tracks included; empty in a list. */
	tracks?: Track[];
}

/** A new album as the form sends it: an empty optional field is left out. */
export interface AlbumInput {
	title: string;
	artist: string;
	releaseDate?: string | null;
}

/** The values of an Album as an edit replaces them: an empty release date or description is cleared. */
export interface AlbumUpdate {
	title: string;
	artist: string;
	releaseDate?: string | null;
	description?: string | null;
}

/** The server refused a request about albums; `status` is its HTTP status. */
export class AlbumError extends Error {
	constructor(
		readonly status: number,
		message?: string
	) {
		super(message ?? albumMessage(status));
	}
}

/** What a refusal means for any request about an Album, when no call has a better thing to say. */
function albumMessage(status: number): string {
	switch (status) {
		case 400:
			return 'An album needs a title and an artist.';
		case 401:
			return 'Your session has expired. Log in again to change albums.';
		case 403:
			return 'You may not change this album. Reload the page and try again.';
		case 404:
			return 'This album no longer exists.';
		case 409:
			return 'Another album of that artist has that title.';
		case 413:
			return 'The image is larger than 2 MB.';
		default:
			return `The server refused the request (${status}).`;
	}
}

function addTracksMessage(status: number): string | undefined {
	switch (status) {
		case 401:
			return 'Your session has expired. Log in again to add tracks to an album.';
		case 403:
			return 'You may not change one of these tracks.';
		case 404:
			return 'This album or one of the tracks no longer exists.';
		case 400:
			return 'Those tracks cannot be added to an album.';
		default:
			return undefined;
	}
}

function setTracksMessage(status: number): string | undefined {
	switch (status) {
		case 403:
			return 'You may not add or remove one of these tracks.';
		case 404:
			return 'This album no longer exists.';
		case 400:
			return 'The tracks cannot be arranged: one is named twice or no longer exists.';
		default:
			return addTracksMessage(status);
	}
}

function coverMessage(status: number): string | undefined {
	switch (status) {
		case 400:
			return 'That is not an image the app can show. Choose a JPEG, PNG or WebP image.';
		default:
			return undefined;
	}
}

/** A release date as a reader writes it ("5 May 1996"), whatever the browser's time zone; empty when unknown. */
export function formatReleaseDate(date?: string | null, locale?: string): string {
	const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(date ?? '');
	if (!date || !match) return date ?? '';
	const [, year, month, day] = match.map(Number);
	return new Intl.DateTimeFormat(locale, { dateStyle: 'long', timeZone: 'UTC' }).format(
		Date.UTC(year, month - 1, day)
	);
}

/** A total length as a reader writes it: "47 min", "1 h 12 min"; empty when none is known. */
export function formatTotalDuration(seconds?: number | null): string {
	if (!seconds || seconds <= 0) return '';
	const minutes = Math.max(1, Math.round(seconds / 60));
	return minutes >= 60 ? `${Math.floor(minutes / 60)} h ${minutes % 60} min` : `${minutes} min`;
}

/** The Catalogue Tracks of an album: the places that still wait for audio. */
export function catalogueTracksOf(album: Pick<Album, 'tracks'>): Track[] {
	return (album.tracks ?? []).filter((track) => track.catalogue);
}

/** Whether the album is by that artist, ignoring case and surrounding spaces. */
export function isBy(album: Pick<Album, 'artist'>, artist: string): boolean {
	return album.artist.trim().toLowerCase() === artist.trim().toLowerCase();
}

/** The API of albums, one call each. `fetchFunc` is SvelteKit's in a load function, the global one by default. */
export class AlbumService {
	readonly #fetch: typeof fetch | undefined;

	constructor(fetchFunc?: typeof fetch) {
		this.#fetch = fetchFunc;
	}

	get #request() {
		return this.#fetch ?? fetch;
	}

	/**
	 * A page of the albums whose title or artist match the words (all of them for an empty query). `after` is the
	 * `nextCursor` of the previous page of the same query: another query starts over.
	 */
	async search(query: string, after: string | null = null): Promise<Page<Album>> {
		let path = `albums/search?q=${encodeURIComponent(query.trim())}`;
		if (after) path += `&after=${encodeURIComponent(after)}`;
		const res = await api.request(this.#request, 'GET', path);
		if (!res.ok) throw new AlbumError(res.status);
		return res.json();
	}

	/**
	 * A page of every album by title, with the counts of its tracks and of those with audio, which the search does not
	 * give. `after` is the `nextCursor` of the previous page.
	 */
	async list(after: string | null = null): Promise<Page<Album>> {
		const res = await api.request(
			this.#request,
			'GET',
			after ? `albums?after=${encodeURIComponent(after)}` : 'albums'
		);
		if (!res.ok) throw new AlbumError(res.status);
		return res.json();
	}

	/** The album with its tracks in order, or null when there is none. */
	async get(id: string): Promise<Album | null> {
		const res = await api.request(this.#request, 'GET', `albums/${encodeURIComponent(id)}`);
		if (res.status === 404) return null;
		if (!res.ok) throw new AlbumError(res.status);
		return res.json();
	}

	async create(input: AlbumInput): Promise<Album> {
		const res = await api.request(this.#request, 'POST', 'albums', {
			title: input.title.trim(),
			artist: input.artist.trim(),
			releaseDate: input.releaseDate || null
		});
		if (!res.ok) throw new AlbumError(res.status);
		return res.json();
	}

	/** Replaces the title, artist, release date and description; the cover and the tracks are not touched. */
	async update(id: string, input: AlbumUpdate): Promise<Album> {
		const res = await api.request(this.#request, 'PUT', `albums/${encodeURIComponent(id)}`, {
			title: input.title.trim(),
			artist: input.artist.trim(),
			releaseDate: input.releaseDate || null,
			description: input.description?.trim() || null
		});
		if (!res.ok) throw new AlbumError(res.status);
		return res.json();
	}

	/** Deletes the album: its tracks with audio stay in the collection, its Catalogue Tracks go. */
	async delete(id: string): Promise<void> {
		const res = await api.request(this.#request, 'DELETE', `albums/${encodeURIComponent(id)}`);
		if (!res.ok) throw new AlbumError(res.status);
	}

	/** Makes the image the album's cover, sent as the request body (JPEG, PNG or WebP, at most 2 MB). */
	async setCover(id: string, image: Blob): Promise<void> {
		const headers: Record<string, string> = { 'Content-Type': image.type };
		const token = api.csrfToken();
		if (token) headers['X-XSRF-TOKEN'] = token;
		const res = await this.#request(`/api/albums/${encodeURIComponent(id)}/cover`, {
			method: 'PUT',
			headers,
			body: image
		});
		if (!res.ok) throw new AlbumError(res.status, coverMessage(res.status));
	}

	/** Removes the cover: the album shows its generated gradient again. */
	async removeCover(id: string): Promise<void> {
		const res = await api.request(
			this.#request,
			'DELETE',
			`albums/${encodeURIComponent(id)}/cover`
		);
		if (!res.ok) throw new AlbumError(res.status);
	}

	/**
	 * Sets the tracks of the album in this order: a track left out with audio leaves the album, a Catalogue Track left
	 * out is deleted, a track from another album moves here. All of it or none.
	 */
	async setTracks(id: string, trackIds: string[]): Promise<void> {
		const res = await api.request(this.#request, 'PUT', `albums/${encodeURIComponent(id)}/tracks`, {
			trackIds
		});
		if (!res.ok) throw new AlbumError(res.status, setTracksMessage(res.status));
	}

	/**
	 * Appends the tracks to the album, in the given order: all of them or none. A 403 means a track is not the
	 * account's to change; the response does not say which.
	 */
	async addTracks(id: string, trackIds: string[]): Promise<void> {
		const res = await api.request(
			this.#request,
			'POST',
			`albums/${encodeURIComponent(id)}/tracks`,
			{
				trackIds
			}
		);
		if (!res.ok) throw new AlbumError(res.status, addTracksMessage(res.status));
	}

	/**
	 * "Search the net": asks the sources now for the track list, the Tunes, the release date and the cover. Throws an
	 * EnrichmentError: 409 when the album lacks an artist or a search for it is running.
	 */
	async enrich(id: string): Promise<AlbumSummary> {
		return enrich<AlbumSummary>(this.#request, 'albums', id);
	}

	/** The albums a tune appears on; empty when the list cannot be had. */
	async ofTune(tuneId: string): Promise<Album[]> {
		const res = await api.request(
			this.#request,
			'GET',
			`tunes/${encodeURIComponent(tuneId)}/albums`
		);
		return res.ok ? res.json() : [];
	}
}

/** The chips of the Albums page: every album, those with audio for every track, those lacking some. */
export type AudioFilter = 'all' | 'complete' | 'missing';

/** How much of an album can be played: all its tracks, some, or none (an album with no track counts as none). */
export function audioOf(
	album: Pick<Album, 'trackCount' | 'playableTrackCount'>
): 'all' | 'some' | 'none' {
	const total = album.trackCount ?? 0;
	const playable = album.playableTrackCount ?? 0;
	if (playable <= 0) return 'none';
	return playable >= total ? 'all' : 'some';
}

/** The badge of an album's card: "3 of 8 with audio", "No audio yet", or none when every track has audio. */
export function audioBadge(album: Pick<Album, 'trackCount' | 'playableTrackCount'>): string | null {
	switch (audioOf(album)) {
		case 'all':
			return null;
		case 'none':
			return 'No audio yet';
		default:
			return `${album.playableTrackCount} of ${album.trackCount} with audio`;
	}
}

/** Whether the album shows under the words (all of them in its title or artist, ignoring case) and the chip. */
export function matchesAlbum(
	album: Pick<Album, 'title' | 'artist' | 'trackCount' | 'playableTrackCount'>,
	text: string,
	audio: AudioFilter = 'all'
): boolean {
	const haystack = `${album.title} ${album.artist ?? ''}`.toLowerCase();
	const words = text.toLowerCase().split(/\s+/).filter(Boolean);
	if (!words.every((word) => haystack.includes(word))) return false;
	const state = audioOf(album);
	return audio === 'all' || (audio === 'complete' ? state === 'all' : state !== 'all');
}

/**
 * The tracks of an album a player can queue, in album order: Catalogue Tracks have no audio and are left out. Each
 * track names the Artist of the album when it has none of its own.
 */
export function playableQueue(album: Pick<Album, 'artist' | 'artistId' | 'tracks'>): PlayerTrack[] {
	return (album.tracks ?? [])
		.filter((track) => !track.catalogue)
		.map((track) => ({
			id: track.id,
			title: track.title,
			owner: track.owner,
			artist: track.artist ?? album.artist,
			artistId: track.artistId ?? album.artistId,
			durationSeconds: track.durationSeconds
		}));
}

/**
 * Queues the tracks of the album with audio, in order, and plays the first one (even when it is the loaded track,
 * which a plain play would pause). Returns false when no track has audio, and then changes nothing.
 */
export function playAlbum(
	album: Pick<Album, 'artist' | 'artistId' | 'tracks'>,
	player: PlayerState = appPlayer
): boolean {
	const queue = playableQueue(album);
	if (queue.length === 0) return false;
	player.playFrom(queue, 0);
	player.paused = false;
	return true;
}

/**
 * The albums the Albums page shows, a page at a time and kept fresh by live events. The list gives every album with
 * its counts and has no filter, so the words and the chip are applied here to what is loaded; while one is active the
 * remaining pages are loaded too, so that the result is complete.
 */
export class AlbumsState {
	/** The loaded pages of the albums. */
	readonly list: PagedList<Album>;
	text = $state('');
	audio = $state<AudioFilter>('all');

	readonly #live: Pick<LiveState, 'on' | 'onReconnect'>;

	constructor(
		service = new AlbumService(),
		live: Pick<LiveState, 'on' | 'onReconnect'> = liveState
	) {
		this.list = new PagedList((after) => service.list(after));
		this.#live = live;
	}

	/** Whether the words or the chip narrow the list. */
	get filtering() {
		return this.audio !== 'all' || this.text.trim() !== '';
	}

	/** Back to every Album. */
	clearFilters() {
		this.text = '';
		this.audio = 'all';
	}

	/** The loaded albums that match the words and the chip. */
	get shown(): Album[] {
		return this.list.items.filter((album) => matchesAlbum(album, this.text, this.audio));
	}

	/** Reads the first page of the albums again. */
	async load() {
		await this.list.reset();
	}

	/** Loads the next page while a filter is active and pages remain, so that no match stays out of sight. */
	async loadRemainingWhileFiltering() {
		while (this.filtering && this.list.hasMore && this.list.status === 'ready' && !this.list.busy) {
			await this.list.loadMore();
		}
	}

	/** Rereads the loaded pages when an album changes, and when events may have been missed. Returns the stop function. */
	follow(): () => void {
		return refreshOnLive(this.#live, ['album.changed'], () => void this.list.reload());
	}
}

/** The browser's albums list. */
export const albums = new AlbumsState();
