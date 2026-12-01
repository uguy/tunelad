import type { Performance, Track } from './Tracks.js';

/** The name of a Tune as a row shows it: the Tune's name, else the name the source listed. */
export function tuneName(performance: Performance): string {
	return performance.tuneName ?? performance.listedName ?? '';
}

/** The names of the Tunes of a Track, in order; none for a Track whose Performances are not known. */
export function tuneNames(track: Track | undefined): string[] {
	return (track?.performances ?? []).map(tuneName).filter(Boolean);
}

/** The Dance types of a Track's Tunes, each once, in the order they first appear. */
export function danceTypes(track: Track | undefined): string[] {
	const types = (track?.performances ?? []).map((p) => p.danceType ?? '').filter(Boolean);
	return [...new Set(types)];
}

/** The first Tune names for a row's second line: "Cooley's, The Kesh +1". */
export function tunePreview(names: string[], shown = 2): string {
	const first = names.slice(0, shown).join(', ');
	return names.length > shown ? `${first} +${names.length - shown}` : first;
}

/** A length as "4:12", or "1:02:03" from an hour. */
export function formatDuration(seconds: number): string {
	const total = Math.max(0, Math.round(seconds));
	const [h, m, s] = [Math.floor(total / 3600), Math.floor((total % 3600) / 60), total % 60];
	const two = (n: number) => String(n).padStart(2, '0');
	return h > 0 ? `${h}:${two(m)}:${two(s)}` : `${m}:${two(s)}`;
}

const UNITS: [Intl.RelativeTimeFormatUnit, number][] = [
	['year', 365 * 86400],
	['month', 30 * 86400],
	['week', 7 * 86400],
	['day', 86400],
	['hour', 3600],
	['minute', 60]
];

/** "2 days ago" for a recent date, "Feb 11, 2025" from a year ago. */
export function formatAdded(iso: string, now = Date.now()): string {
	const then = new Date(iso).getTime();
	if (Number.isNaN(then)) return '';
	const seconds = Math.max(0, (now - then) / 1000);
	if (seconds >= 365 * 86400) {
		return new Date(then).toLocaleDateString('en', {
			year: 'numeric',
			month: 'short',
			day: 'numeric'
		});
	}
	const formatter = new Intl.RelativeTimeFormat('en', { numeric: 'auto' });
	for (const [unit, size] of UNITS) {
		if (seconds >= size) return formatter.format(-Math.floor(seconds / size), unit);
	}
	return 'just now';
}
