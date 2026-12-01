import { formatTime } from './artwork.js';

/** How far the arrow keys move the playback position (seconds). */
export const SEEK_STEP = 5;

/** The tolerance when deciding which Tune a position is in or which start lies ahead (seconds). */
const EPSILON = 0.5;

/** A Tune of a Track as the seek control needs it. */
export interface Start {
	/** Where the Performance starts (seconds). */
	seconds: number;
	/** The Tune's name. */
	name: string;
}

/**
 * Where a key sends the playback position (seconds), or null when the key does nothing here: the arrows move five
 * seconds, Home and End go to the ends, PageUp and PageDown go to the start of the previous and next Performance.
 * PageUp from within a Performance goes back to its own start only when more than a second has played of it, as a
 * Previous button does, so that pressing it again keeps going back.
 */
export function seekTarget(
	key: string,
	time: number,
	duration: number,
	starts: readonly number[]
): number | null {
	const clamp = (seconds: number) => Math.max(0, Math.min(duration, seconds));
	switch (key) {
		case 'ArrowRight':
		case 'ArrowUp':
			return clamp(time + SEEK_STEP);
		case 'ArrowLeft':
		case 'ArrowDown':
			return clamp(time - SEEK_STEP);
		case 'Home':
			return 0;
		case 'End':
			return duration;
		case 'PageDown': {
			const next = starts.filter((s) => s > time + EPSILON).sort((a, b) => a - b)[0];
			return next === undefined ? null : clamp(next);
		}
		case 'PageUp': {
			const before = starts.filter((s) => s < time - 1).sort((a, b) => b - a)[0];
			return before === undefined ? (time > 0 ? 0 : null) : clamp(before);
		}
		default:
			return null;
	}
}

/** The position, from 0, of the Performance playing at `time`, or -1 before the first one starts. */
export function tuneAt(time: number, starts: readonly Start[]): number {
	let found = -1;
	starts.forEach((start, i) => {
		if (
			start.seconds <= time + EPSILON / 10 &&
			(found < 0 || start.seconds >= starts[found].seconds)
		)
			found = i;
	});
	return found;
}

/** What a screen reader says of the position: "1:24 of 4:12, tune 1 Drowsy Maggie". */
export function seekValueText(time: number, duration: number, starts: readonly Start[]): string {
	const base = duration > 0 ? `${formatTime(time)} of ${formatTime(duration)}` : formatTime(time);
	const at = tuneAt(time, starts);
	return at < 0 ? base : `${base}, tune ${at + 1} ${starts[at].name}`;
}
