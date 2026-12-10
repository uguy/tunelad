import type { Cell, Row, Table } from '../explore.svelte.js';

/**
 * Readers of the props of a node. A layout comes from the server, but a component never trusts it: a prop that is not
 * of the expected shape reads as absent, and the component then renders nothing.
 */

export function text(value: unknown): string | undefined {
	return typeof value === 'string' ? value : undefined;
}

/** An integer within the range, or the fallback. */
export function int(value: unknown, min: number, max: number, fallback: number): number {
	return typeof value === 'number' && Number.isInteger(value) && value >= min && value <= max
		? value
		: fallback;
}

export function cellText(value: unknown): string {
	if (value === null || value === undefined) return '–';
	if (typeof value === 'number') return value.toLocaleString('en');
	if (typeof value === 'string' || typeof value === 'boolean') return String(value);
	return '–';
}

function isCell(value: unknown): value is Cell {
	return value === null || ['string', 'number', 'boolean'].includes(typeof value);
}

/** The data prop as a table, or undefined when it is not one. */
export function table(value: unknown): Table | undefined {
	if (typeof value !== 'object' || value === null) return undefined;
	const { columns, rows } = value as { columns?: unknown; rows?: unknown };
	if (!Array.isArray(columns) || !columns.every((c) => typeof c === 'string')) return undefined;
	if (!Array.isArray(rows)) return undefined;
	const clean: Row[] = [];
	for (const row of rows) {
		if (typeof row !== 'object' || row === null) return undefined;
		const { cells, href } = row as { cells?: unknown; href?: unknown };
		if (!Array.isArray(cells) || !cells.every(isCell)) return undefined;
		clean.push({ cells, href: safePath(href) });
	}
	return { columns, rows: clean };
}

/** A link target must be a path of this app: never another site, never a script. */
export function safePath(href: unknown): string | undefined {
	return typeof href === 'string' && /^\/(?![/\\])/.test(href) ? href : undefined;
}

/** The column's position, or -1. */
export function columnIndex(data: Table, name: unknown): number {
	return typeof name === 'string' ? data.columns.indexOf(name) : -1;
}

/** A column read as numbers, with the label of each row: rows whose figure is not a number are left out. */
export function series(
	data: Table,
	labelColumn: unknown,
	valueColumn: unknown
): { label: string; value: number }[] | undefined {
	const l = columnIndex(data, labelColumn);
	const v = columnIndex(data, valueColumn);
	if (l < 0 || v < 0) return undefined;
	return data.rows.flatMap((row) => {
		const value = row.cells[v];
		return typeof value === 'number' && Number.isFinite(value)
			? [{ label: cellText(row.cells[l]), value }]
			: [];
	});
}

export interface Option {
	label: string;
	text: string;
}

export function options(value: unknown): Option[] | undefined {
	if (!Array.isArray(value)) return undefined;
	const out: Option[] = [];
	for (const o of value) {
		const { label, text: t } = (o ?? {}) as { label?: unknown; text?: unknown };
		if (typeof label !== 'string' || typeof t !== 'string') return undefined;
		out.push({ label, text: t });
	}
	return out;
}
