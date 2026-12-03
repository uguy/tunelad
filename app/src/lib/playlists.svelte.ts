import * as api from './api.js';
import { PagedList, type Page } from './paging.svelte.js';
import { toast } from './ui/toast.svelte.js';
import type { Track } from '../routes/tracks/Tracks.js';

/** A playlist without its tracks, as the API lists it. */
export interface PlaylistSummary {
	id: string;
	name: string;
	description?: string | null;
	trackCount: number;
	updatedAt: string;
}

/** A playlist with its tracks in order. */
export interface Playlist extends PlaylistSummary {
	tracks: Track[];
}

/** The server refused a change to a playlist; `status` is its HTTP status. */
export class PlaylistError extends Error {
	constructor(readonly status: number) {
		super(
			status === 400
				? 'A playlist needs a name of up to 80 characters.'
				: status === 401
					? 'Your session has expired. Log in again.'
					: status === 404
						? 'This playlist or track no longer exists.'
						: status === 409
							? 'The playlist changed meanwhile. Try again.'
							: `The server refused the change (${status}).`
		);
	}
}

/** The API of playlists, one call each. Throws a {@link PlaylistError} when the server refuses. */
export class PlaylistService {
	readonly #fetch: typeof fetch | undefined;

	constructor(fetchFunc?: typeof fetch) {
		this.#fetch = fetchFunc;
	}

	async #call(method: string, path: string, body?: unknown): Promise<Response> {
		const res = await api.request(this.#fetch ?? fetch, method, path, body);
		if (!res.ok) throw new PlaylistError(res.status);
		return res;
	}

	/** A page of the playlists; `after` is the `nextCursor` of the previous page (none for the first). */
	async list(after: string | null = null): Promise<Page<PlaylistSummary>> {
		const path = after ? `playlists?after=${encodeURIComponent(after)}` : 'playlists';
		return (await this.#call('GET', path)).json();
	}

	async get(id: string): Promise<Playlist> {
		return (await this.#call('GET', `playlists/${encodeURIComponent(id)}`)).json();
	}

	async create(name: string, description?: string): Promise<PlaylistSummary> {
		return (
			await this.#call('POST', 'playlists', { name, description: description || null })
		).json();
	}

	async rename(id: string, name: string, description?: string | null): Promise<PlaylistSummary> {
		return (
			await this.#call('PUT', `playlists/${encodeURIComponent(id)}`, {
				name,
				description: description || null
			})
		).json();
	}

	async delete(id: string): Promise<void> {
		await this.#call('DELETE', `playlists/${encodeURIComponent(id)}`);
	}

	async addTrack(id: string, trackId: string): Promise<void> {
		await this.#call(
			'PUT',
			`playlists/${encodeURIComponent(id)}/tracks/${encodeURIComponent(trackId)}`
		);
	}

	async removeTrack(id: string, trackId: string): Promise<void> {
		await this.#call(
			'DELETE',
			`playlists/${encodeURIComponent(id)}/tracks/${encodeURIComponent(trackId)}`
		);
	}

	async reorder(id: string, trackIds: string[]): Promise<void> {
		await this.#call('PUT', `playlists/${encodeURIComponent(id)}/tracks`, trackIds);
	}
}

/**
 * The logged-in user's playlists, as a list: one copy for the whole app, so that the "Add to playlist" menu, the
 * playlists page and the account page always agree. An anonymous visitor has none.
 */
export class PlaylistState {
	/** The loaded pages of the playlists, with *Load more* for the next ones. */
	readonly list: PagedList<PlaylistSummary>;
	/** Whether the server has answered at least once, so that "none" can be told from "not known yet". */
	loaded = $state(false);

	readonly service: PlaylistService;
	#unauthorized = false;

	constructor(fetchFunc?: typeof fetch) {
		this.service = new PlaylistService(fetchFunc);
		this.list = new PagedList(async (after) => {
			try {
				return await this.service.list(after);
			} catch (e) {
				this.#unauthorized = e instanceof PlaylistError && e.status === 401;
				throw e;
			}
		});
	}

	get items(): PlaylistSummary[] {
		return this.list.items;
	}

	/**
	 * Rereads the playlists that are loaded (the first page when none is). A failure keeps what is shown, and the
	 * latest fetch wins. Returns whether it worked.
	 */
	async load(): Promise<boolean> {
		this.#unauthorized = false;
		await this.list.reload();
		if (this.#unauthorized) {
			this.clear();
			return false;
		}
		if (this.list.status !== 'ready') return false;
		this.loaded = true;
		return true;
	}

	/** Forgets the playlists, as when the user logs out. */
	clear() {
		this.list.clear();
		this.loaded = false;
	}

	/** Creates a playlist; null, with the user told, when the server refuses. */
	async create(name: string, description?: string): Promise<PlaylistSummary | null> {
		try {
			const created = await this.service.create(name.trim(), description?.trim());
			void this.load();
			return created;
		} catch (e) {
			toast.error(errorMessage(e, 'Could not create the playlist. Try again.'));
			return null;
		}
	}

	/**
	 * Appends the tracks, in the order given, to the playlist, skipping those it already holds. Says how many went in
	 * and how many were there already; null, with the user told, when the server refuses.
	 */
	async addTracks(
		playlist: PlaylistSummary,
		tracks: { id: string; title: string }[]
	): Promise<AddedTracks | null> {
		try {
			// eslint-disable-next-line svelte/prefer-svelte-reactivity -- a lookup, not state
			const held = new Set((await this.service.get(playlist.id)).tracks.map((t) => t.id));
			const missing = tracks.filter((track) => !held.has(track.id));
			// One after the other, so that they land in the order of the list
			for (const track of missing) await this.service.addTrack(playlist.id, track.id);
			void this.load();
			const result = { added: missing.length, already: tracks.length - missing.length };
			toast.show(addedMessage(result, playlist.name));
			return result;
		} catch (e) {
			toast.error(errorMessage(e, 'Could not add the tracks to the playlist. Try again.'));
			return null;
		}
	}

	/** Adds the track to the playlist and says so; returns whether it worked. */
	async addTrack(
		playlist: PlaylistSummary,
		track: { id: string; title: string }
	): Promise<boolean> {
		try {
			await this.service.addTrack(playlist.id, track.id);
			toast.show(`Added “${track.title}” to ${playlist.name}.`);
			void this.load();
			return true;
		} catch (e) {
			toast.error(errorMessage(e, 'Could not add the track to the playlist. Try again.'));
			return false;
		}
	}
}

/** What adding a selection did: how many Tracks went in, and how many the playlist already held. */
export interface AddedTracks {
	added: number;
	already: number;
}

function errorMessage(e: unknown, fallback: string): string {
	return e instanceof PlaylistError ? e.message : fallback;
}

const tracksOf = (n: number) => `${n} ${n === 1 ? 'track' : 'tracks'}`;

/** "2 tracks added to Session tunes, 1 was already there." */
export function addedMessage({ added, already }: AddedTracks, playlistName: string): string {
	if (added === 0) {
		return already === 1
			? `That track was already in ${playlistName}.`
			: `All ${already} tracks were already in ${playlistName}.`;
	}
	const tail =
		already === 0
			? ''
			: already === 1
				? ', 1 was already there'
				: `, ${already} were already there`;
	return `${tracksOf(added)} added to ${playlistName}${tail}.`;
}

/** The browser's playlists. */
export const playlists = new PlaylistState();
