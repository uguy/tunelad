/** "12 tracks" for the number of Tracks a Tune or Set is heard in; null when the list does not say. */
export function tracksHeard(count: number | null | undefined): string | null {
	if (count === null || count === undefined) return null;
	return count === 1 ? '1 track' : `${count} tracks`;
}
