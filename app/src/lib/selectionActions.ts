import { canChange } from './permissions.js';
import type { Account } from './session.svelte.js';
import type { Track } from '../routes/tracks/Tracks.js';

/** "3 tracks", "1 track". */
export const tracksOf = (n: number) => `${n} ${n === 1 ? 'track' : 'tracks'}`;

/** The selected Tracks, in the list's order (what the actions send and name). */
export function selectedTracks(tracks: Track[], ids: string[]): Track[] {
	const picked = new Set(ids);
	return tracks.filter((track) => picked.has(track.id));
}

/**
 * The Artist the Tracks share, ignoring case and surrounding spaces (as written by the first of them), or null when
 * they differ or one has none.
 */
export function commonArtist(tracks: Track[]): string | null {
	const first = tracks[0]?.artist?.trim();
	if (!first) return null;
	const same = tracks.every((t) => t.artist?.trim().toLowerCase() === first.toLowerCase());
	return same ? first : null;
}

/** The distinct Artists of the Tracks, in order of first appearance. */
export function artistsOf(tracks: Track[]): string[] {
	const seen = new Map<string, string>();
	for (const track of tracks) {
		const name = track.artist?.trim();
		if (name && !seen.has(name.toLowerCase())) seen.set(name.toLowerCase(), name);
	}
	return [...seen.values()];
}

/**
 * Why a refused selection was refused: the server answers 403 without a body, so the Tracks the Account may not change
 * are found here, from what the selection holds. A Catalogue Track is open to any Account, and `except` names Tracks
 * the request does not move (those already on the Album).
 */
export function refusedTracks(account: Account | null, tracks: Track[], except?: Track[]): Track[] {
	const left = new Set((except ?? []).map((t) => t.id));
	return tracks.filter((t) => !t.catalogue && !left.has(t.id) && !canChange(account, t));
}

/** "“A”", "“A” and “B”", "“A”, “B” and “C”". */
function named(titles: string[]): string {
	const quoted = titles.map((title) => `“${title}”`);
	return quoted.length < 2
		? quoted.join('')
		: `${quoted.slice(0, -1).join(', ')} and ${quoted.at(-1)}`;
}

/** The message for a refused change: names the Tracks, and says nothing was changed. */
export function refusalMessage(refused: Track[], doing: string): string {
	return refused.length === 0
		? `Nothing was ${doing}: you may not change one of these tracks.`
		: `Nothing was ${doing}: you may not change ${named(refused.map((t) => t.title))}.`;
}
