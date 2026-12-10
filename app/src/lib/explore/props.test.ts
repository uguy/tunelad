import { describe, expect, it } from 'vitest';
import { cellText, int, safePath, series, table } from './props.js';

describe('props', () => {
	it('keeps only paths of this app as links', () => {
		expect(safePath('/tunes/1')).toBe('/tunes/1');
		for (const bad of [
			'//evil.test',
			'https://evil.test',
			'javascript:alert(1)',
			'/\\evil',
			1,
			undefined
		])
			expect(safePath(bad)).toBeUndefined();
	});

	it('reads a table, and refuses a malformed one', () => {
		expect(
			table({ columns: ['a'], rows: [{ cells: ['x', 2], href: '/tunes/1' }] })?.rows[0].href
		).toBe('/tunes/1');
		expect(table({ columns: ['a'], rows: [{ cells: [{}] }] })).toBeUndefined();
		expect(table('nope')).toBeUndefined();
		expect(table(null)).toBeUndefined();
	});

	it('reads a series and leaves out rows without a number', () => {
		const data = table({
			columns: ['l', 'v'],
			rows: [{ cells: ['a', 1] }, { cells: ['b', 'x'] }]
		})!;
		expect(series(data, 'l', 'v')).toEqual([{ label: 'a', value: 1 }]);
		expect(series(data, 'l', 'missing')).toBeUndefined();
	});

	it('falls back for an integer out of range, and shows a dash for no value', () => {
		expect(int(9, 1, 4, 1)).toBe(1);
		expect(int(3, 1, 4, 1)).toBe(3);
		expect(cellText(null)).toBe('–');
		expect(cellText(1234)).toBe('1,234');
	});
});
