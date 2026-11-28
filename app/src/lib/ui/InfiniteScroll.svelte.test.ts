import { afterEach, describe, expect, it, vi } from 'vitest';
import { render } from 'vitest-browser-svelte';
import { page } from 'vitest/browser';
import InfiniteScroll from './InfiniteScroll.svelte';
import { PagedList } from '../paging.svelte.js';

afterEach(() => {
	vi.unstubAllGlobals();
	document.body.style.paddingTop = '';
});

/** A list of 1..total, `size` at a time, already holding its first page. */
async function loaded(total: number, size: number, fail = { on: false }) {
	const list = new PagedList<number>(async (after) => {
		if (fail.on) throw new Error('down');
		const from = after === null ? 0 : Number(after);
		return {
			items: Array.from({ length: Math.min(size, total - from) }, (_, i) => from + i + 1),
			nextCursor: from + size < total ? String(from + size) : null
		};
	});
	await list.reset();
	return list;
}

describe('InfiniteScroll', () => {
	it('offers a Load more button that loads the next page, and goes at the end of the list', async () => {
		vi.stubGlobal('IntersectionObserver', undefined);
		const list = await loaded(3, 2);
		await render(InfiniteScroll, { list, label: 'tunes' });

		await page.getByRole('button', { name: 'Load more tunes' }).click();

		expect(list.items).toEqual([1, 2, 3]);
		await expect.element(page.getByRole('button')).not.toBeInTheDocument();
	});

	it('loads the next page when the sentinel comes into view', async () => {
		let notify: (entries: { isIntersecting: boolean }[]) => void = () => {};
		vi.stubGlobal(
			'IntersectionObserver',
			class {
				constructor(callback: typeof notify) {
					notify = callback;
				}
				observe() {}
				disconnect() {}
			}
		);
		const list = await loaded(6, 2);
		// the sentinel starts far below the viewport, so nothing fills the viewport and only the observer loads
		document.body.style.paddingTop = '5000px';
		await render(InfiniteScroll, { list, label: 'tunes' });

		notify([{ isIntersecting: false }]);
		expect(list.items).toEqual([1, 2]);
		notify([{ isIntersecting: true }]);

		await vi.waitFor(() => expect(list.items).toEqual([1, 2, 3, 4]));
	});

	it('announces a failure and retries from the button', async () => {
		vi.stubGlobal('IntersectionObserver', undefined);
		const fail = { on: false };
		const list = await loaded(4, 2, fail);
		await render(InfiniteScroll, { list, label: 'tunes' });

		fail.on = true;
		await page.getByRole('button', { name: 'Load more tunes' }).click();
		await expect
			.element(page.getByRole('alert'))
			.toHaveTextContent('More tunes could not be loaded.');
		expect(list.items).toEqual([1, 2]);

		fail.on = false;
		await page.getByRole('button', { name: 'Load more tunes' }).click();
		expect(list.items).toEqual([1, 2, 3, 4]);
		await expect.element(page.getByRole('alert')).not.toBeInTheDocument();
	});
});
