/**
 * Up to two capital letters standing in for a cover: the first letters of the first two words of the title, so the
 * tonal tile that replaces the artwork still tells neighbours apart. Empty when the title has no letter or digit.
 */
export function artworkInitials(title: string | undefined): string {
	const words = (title ?? '').match(/[\p{L}\p{N}]+/gu) ?? [];
	return words
		.slice(0, 2)
		.map((word) => word[0].toLocaleUpperCase())
		.join('');
}

/** Seconds as `m:ss` (or `h:mm:ss`); `0:00` for anything that is not a finite, non-negative number. */
export function formatTime(seconds: number): string {
	if (!Number.isFinite(seconds) || seconds < 0) return '0:00';
	const whole = Math.floor(seconds);
	const h = Math.floor(whole / 3600);
	const m = Math.floor((whole % 3600) / 60);
	const s = String(whole % 60).padStart(2, '0');
	return h > 0 ? `${h}:${String(m).padStart(2, '0')}:${s}` : `${m}:${s}`;
}
