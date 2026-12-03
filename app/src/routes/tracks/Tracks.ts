import * as api from '#lib/api.js';
import { enrich } from '#lib/enrichment.js';
import type { Page } from '#lib/paging.svelte.js';
import type { TuneSet } from '../sets/Sets.js';
import type { PerformanceInput } from './Performances.js';
import {
	sendTrack,
	TrackUploadError,
	type TrackUpload,
	type UploadOptions
} from '#lib/trackUpload.js';

export {
	ACCEPTED_FILES,
	MAX_FILE_SIZE,
	SUPPORTED_EXTENSIONS,
	TrackUploadError,
	checkFile,
	progressFraction,
	uploadErrorMessage,
	type TrackUpload,
	type UploadOptions
} from '#lib/trackUpload.js';

/** Where a performance stands in identification of the audio. */
export type IdentificationState = 'pending' | 'identified' | 'nothing_found' | 'corrected';

/** A track as the API returns it. */
export interface Track {
	id: string;
	title: string;
	/** Absent when the track has none. */
	description?: string | null;
	artist?: string | null;
	/** The Artist's id: the API does not send it yet, so a name links to the Artist page only when it is there. */
	artistId?: string | null;
	album?: string | null;
	/** Null for a Catalogue Track, which has no audio yet. */
	format: string;
	/** A Catalogue Track: a place on an Album with no audio yet, so nothing to play. */
	catalogue?: boolean;
	albumId?: string | null;
	albumPosition?: number | null;
	owner?: { id: string; displayName: string } | null;
	/** When the track was added (ISO 8601). The API does not send it yet: a row shows the column when it is there. */
	createdAt?: string | null;
	/** The audio's length in seconds. The API does not send it yet: a row shows the column when it is there. */
	durationSeconds?: number | null;
	tags?: string[];
	/** The set the track records: absent from search results and from tracks stored before sets existed. */
	set?: TuneSet | null;
	/** One performance per tune of the set, in order: absent from search results. */
	performances?: Performance[];
	/**
	 * The analysis of the audio could not be done (cleared by a retry). The API sends it on every Track resource and
	 * search results carry false: the row reads it from the Track whole.
	 */
	identificationFailed?: boolean;
}

/** One tune as played in a track. */
export interface Performance {
	position: number;
	/** Absent for an unresolved Performance, which only has the name the source listed. */
	tuneId?: string | null;
	tuneName?: string | null;
	/** The tune name as the source listed it. */
	listedName?: string | null;
	danceType?: string | null;
	startOffsetSeconds: number;
	key?: string | null;
	notes?: string | null;
	abc?: string | null;
	identification?: IdentificationState;
}

/** The waveform of a track's audio: its peaks, from 0 to 1, once `READY`; none while `PENDING` or when `FAILED`. */
export interface Waveform {
	status: 'PENDING' | 'READY' | 'FAILED';
	peaks: number[];
}

/** Whether a track's audio can be played: `PENDING` while the server converts it, `FAILED` when it could not. */
export interface Audio {
	status: 'PENDING' | 'READY' | 'FAILED';
}

/** Formats a browser cannot play as they are uploaded: the server converts them, and says when they are ready. */
export const CONVERTED_FORMATS = ['WMA'];

/** A track's metadata as an edit replaces it: an omitted description, artist or album is cleared. */
export interface TrackEdit {
	title: string;
	description?: string | null;
	artist?: string | null;
	album?: string | null;
	/** One entry per performance, in order; omitted leaves them unchanged. */
	performances?: PerformanceInput[];
}

/** The server refused a change to a track; `status` is its HTTP status. */
export class TrackChangeError extends Error {
	constructor(readonly status: number) {
		super(
			status === 403
				? 'You may not change this track.'
				: status === 404
					? 'This track no longer exists.'
					: status === 400
						? 'A track needs a title, and performances that fit.'
						: `The server refused the change (${status}).`
		);
	}
}

export default class TrackService {
	#fetchFunc: typeof fetch;

	/** `fetchFunc` is the fetch to use: SvelteKit's in a load function, the global one by default. */
	constructor(fetchFunc: typeof fetch = fetch) {
		this.#fetchFunc = fetchFunc;
	}

	/**
	 * A page of the tracks matching the query (all of them for an empty one), best match first or newest first;
	 * `after` is the `nextCursor` of the previous page (none for the first). Throws when the search fails.
	 */
	async findAll(query: string, after: string | null = null): Promise<Page<Track>> {
		const params = new URLSearchParams({ q: query });
		if (after) params.set('after', after);
		const res = await api.request(this.#fetchFunc, 'GET', `tracks/search?${params}`);
		if (!res.ok) throw new Error(`Searching tracks failed: ${res.status}`);
		return await res.json();
	}

	/** A page of the tracks to review (no album or no set, neither a session recording nor a catalogue track). */
	async findReview(after: string | null = null): Promise<Page<Track>> {
		const params = new URLSearchParams({ review: 'true' });
		if (after) params.set('after', after);
		const res = await api.request(this.#fetchFunc, 'GET', `tracks?${params}`);
		if (!res.ok) throw new Error(`Loading the tracks to review failed: ${res.status}`);
		return await res.json();
	}

	/** A page of the logged-in user's favourite tracks, most recently marked first. Throws when it cannot be had. */
	async findFavourites(after: string | null = null): Promise<Page<Track>> {
		const params = new URLSearchParams();
		if (after) params.set('after', after);
		const res = await api.request(
			this.#fetchFunc,
			'GET',
			`me/favourites${params.size ? `?${params}` : ''}`
		);
		if (!res.ok) throw new Error(`Loading favourites failed: ${res.status}`);
		return await res.json();
	}

	/** The track with that id, or null when there is none or it cannot be fetched. */
	async findOne(id: string): Promise<Track | null> {
		try {
			const res = await api.request(this.#fetchFunc, 'GET', `tracks/${encodeURIComponent(id)}`);
			return res.ok ? await res.json() : null;
		} catch {
			return null;
		}
	}

	/** The waveform of the track, or null when the track does not exist or the waveform cannot be fetched. */
	async findWaveform(id: string): Promise<Waveform | null> {
		try {
			const res = await api.request(
				this.#fetchFunc,
				'GET',
				`tracks/${encodeURIComponent(id)}/waveform`
			);
			return res.ok ? await res.json() : null;
		} catch {
			return null;
		}
	}

	/** The state of the track's audio, or null when the track does not exist or it cannot be fetched. */
	async findAudio(id: string): Promise<Audio | null> {
		try {
			const res = await api.request(
				this.#fetchFunc,
				'GET',
				`tracks/${encodeURIComponent(id)}/audio`
			);
			return res.ok ? await res.json() : null;
		} catch {
			return null;
		}
	}

	/** Replaces the track's metadata and returns the updated track; throws a {@link TrackChangeError} if refused. */
	async update(id: string, edit: TrackEdit): Promise<Track> {
		const res = await api.request(this.#fetchFunc, 'PUT', `tracks/${encodeURIComponent(id)}`, edit);
		if (!res.ok) throw new TrackChangeError(res.status);
		return await res.json();
	}

	/** Gives the Artist of that name to every track, in one change: all of them or none. Throws a {@link TrackChangeError}. */
	async setArtist(trackIds: string[], artist: string): Promise<void> {
		const res = await api.request(this.#fetchFunc, 'PATCH', 'tracks', { trackIds, artist });
		if (!res.ok) throw new TrackChangeError(res.status);
	}

	/**
	 * "Search the net": runs the enrichment of the track again in the background (202); what it finds arrives through
	 * the live events. Throws an EnrichmentError when refused.
	 */
	async enrich(id: string): Promise<void> {
		await enrich<void>(this.#fetchFunc, 'tracks', id);
	}

	/** Asks the server to hear the track's audio again; throws a {@link TrackChangeError} if refused. */
	async identify(id: string): Promise<void> {
		const res = await api.request(
			this.#fetchFunc,
			'POST',
			`tracks/${encodeURIComponent(id)}/identification`
		);
		if (!res.ok) throw new TrackChangeError(res.status);
	}

	/**
	 * Uploads a new track and returns it as the server stored it; see {@link sendTrack}.
	 */
	upload(upload: TrackUpload, options: UploadOptions = {}): Promise<Track> {
		return sendTrack<Track>(upload, options);
	}

	/** The Catalogue Tracks that may be the recording the track holds; empty when none or when they cannot be had. */
	async catalogueSuggestions(id: string): Promise<Track[]> {
		try {
			const res = await api.request(
				this.#fetchFunc,
				'GET',
				`tracks/${encodeURIComponent(id)}/catalogue-suggestions`
			);
			return res.ok ? await res.json() : [];
		} catch {
			return [];
		}
	}

	/** Gives the file to a Catalogue Track and returns it as an ordinary track; throws a {@link TrackUploadError}. */
	async attachAudio(id: string, file: File): Promise<Track> {
		const form = new FormData();
		form.append('file', file);
		const token = api.csrfToken();
		let res: Response;
		try {
			res = await this.#fetchFunc(`/api/tracks/${encodeURIComponent(id)}/audio`, {
				method: 'POST',
				headers: token ? { 'X-XSRF-TOKEN': token } : {},
				body: form
			});
		} catch {
			throw new TrackUploadError(0);
		}
		if (!res.ok) throw new TrackUploadError(res.status);
		return await res.json();
	}

	/** Deletes the track; throws a {@link TrackChangeError} if refused. */
	async delete(id: string) {
		const res = await api.request(this.#fetchFunc, 'DELETE', `tracks/${encodeURIComponent(id)}`);
		if (!res.ok) throw new TrackChangeError(res.status);
	}
}
