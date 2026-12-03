import { describe, expect, it } from 'vitest';
import { Selection } from './selection.svelte.js';

const order = ['a', 'b', 'c', 'd', 'e'];

describe('the selection of a list', () => {
	it('picks and drops rows one at a time', () => {
		const selection = new Selection();

		selection.toggle('b', order);
		selection.toggle('d', order);
		expect(selection.count).toBe(2);
		expect(selection.has('b')).toBe(true);

		selection.toggle('b', order);
		expect(selection.ids).toEqual(['d']);
	});

	it('selects the range from the last row picked with shift', () => {
		const selection = new Selection();
		selection.toggle('a', order);

		selection.toggle('d', order, true);

		expect(selection.inOrder(order)).toEqual(['a', 'b', 'c', 'd']);
	});

	it('selects a range upwards, and from the row picked last', () => {
		const selection = new Selection();
		selection.toggle('d', order);
		selection.toggle('e', order);

		selection.toggle('b', order, true);

		expect(selection.inOrder(order)).toEqual(['b', 'c', 'd', 'e']);
	});

	it('picks only the row when shift is held and no row was picked before', () => {
		const selection = new Selection();

		selection.toggle('c', order, true);

		expect(selection.ids).toEqual(['c']);
	});

	it('gives the ids in the list order, whatever the order they were picked in', () => {
		const selection = new Selection();
		selection.toggle('d', order);
		selection.toggle('a', order);

		expect(selection.inOrder(order)).toEqual(['a', 'd']);
	});

	it('is cleared, and a range starts afresh after that', () => {
		const selection = new Selection();
		selection.toggle('a', order);

		selection.clear();
		selection.toggle('c', order, true);

		expect(selection.ids).toEqual(['c']);
	});

	it('drops the rows the list no longer shows', () => {
		const selection = new Selection();
		selection.toggle('a', order);
		selection.toggle('b', order);

		selection.prune(['b', 'c']);

		expect(selection.ids).toEqual(['b']);
	});
});
