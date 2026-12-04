/** The look shared by the filter chips of the list pages: the active one is tinted. */
export const chip =
	'hit rounded-full px-3 text-xs font-semibold transition-colors pointer-coarse:px-4';
export const chipOff = 'bg-chip text-ink-muted hover:bg-accent-soft hover:text-accent-ink';
export const chipOn = 'bg-accent-soft text-accent-ink';

/** The look shared by the filter fields of the toolbars. */
export const pill =
	'rounded-full border-line bg-surface px-4 text-sm focus:border-accent focus:ring-accent';

/** "5 albums", "1 album", "40+ albums" while more pages wait. */
export function countLabel(n: number, more: boolean, one: string, many: string): string {
	return `${n}${more ? '+' : ''} ${n === 1 && !more ? one : many}`;
}
