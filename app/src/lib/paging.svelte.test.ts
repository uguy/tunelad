import { describe, expect, it } from 'vitest';
import { PagedList, type Page } from './paging.svelte.js';

/** A server of the numbers 1..total, `size` at a time; `calls` records the cursors asked for. */
function numbers(total: number, size: number) {
	const calls: (string | null)[] = [];
	const gates: (() => void)[] = [];
	let hold = false;
	const state = { total, fail: false };
	const fetchPage = async (after: string | null): Promise<Page<number>> => {
		calls.push(after);
		if (hold) await new Promise<void>((resolve) => gates.push(resolve));
		if (state.fail) throw new Error('down');
		const from = after === null ? 0 : Number(after);
		const items = Array.from(
			{ length: Math.min(size, state.total - from) },
			(_, i) => from + i + 1
		);
		return { items, nextCursor: from + size < state.total ? String(from + size) : null };
	};
	return {
		fetchPage,
		calls,
		state,
		hold: () => (hold = true),
		release: () => {
			hold = false;
			gates.splice(0).forEach((open) => open());
		}
	};
}

describe('PagedList', () => {
	it('reads the first page on reset, then appends the next ones until the last', async () => {
		const server = numbers(5, 2);
		const list = new PagedList(server.fetchPage);

		await list.reset();
		expect(list.items).toEqual([1, 2]);
		expect(list.hasMore).toBe(true);
		await list.loadMore();
		await list.loadMore();

		expect(list.items).toEqual([1, 2, 3, 4, 5]);
		expect(list.hasMore).toBe(false);
		await list.loadMore();
		expect(server.calls).toEqual([null, '2', '4']);
	});

	it('starts no second request while one is under way', async () => {
		const server = numbers(6, 2);
		const list = new PagedList(server.fetchPage);
		await list.reset();

		server.hold();
		const first = list.loadMore();
		const second = list.loadMore();
		server.release();
		await Promise.all([first, second]);

		expect(list.items).toEqual([1, 2, 3, 4]);
		expect(server.calls).toEqual([null, '2']);
	});

	it('keeps what is loaded when a page fails, and retries it', async () => {
		const server = numbers(4, 2);
		const list = new PagedList(server.fetchPage);
		await list.reset();

		server.state.fail = true;
		await list.loadMore();
		expect(list.status).toBe('error');
		expect(list.items).toEqual([1, 2]);
		expect(list.hasMore).toBe(true);

		server.state.fail = false;
		await list.loadMore();
		expect(list.status).toBe('ready');
		expect(list.items).toEqual([1, 2, 3, 4]);
	});

	it('reports a failure of the first page', async () => {
		const server = numbers(4, 2);
		server.state.fail = true;
		const list = new PagedList(server.fetchPage);

		await list.reset();

		expect(list.status).toBe('error');
		expect(list.items).toEqual([]);
	});

	it('reload reads again as many pages as were loaded and swaps them in at once', async () => {
		const server = numbers(7, 2);
		const list = new PagedList(server.fetchPage);
		await list.reset();
		await list.loadMore();
		server.calls.length = 0;

		server.state.total = 8;
		await list.reload();

		expect(server.calls).toEqual([null, '2']);
		expect(list.items).toEqual([1, 2, 3, 4]);
		expect(list.hasMore).toBe(true);
		await list.loadMore();
		expect(list.items).toEqual([1, 2, 3, 4, 5, 6]);
	});

	it('reload keeps the loaded items when it fails', async () => {
		const server = numbers(4, 2);
		const list = new PagedList(server.fetchPage);
		await list.reset();

		server.state.fail = true;
		await list.reload();

		expect(list.status).toBe('error');
		expect(list.items).toEqual([1, 2]);
	});

	it('ignores the answer of a request that a reset overtook', async () => {
		const server = numbers(6, 2);
		const list = new PagedList(server.fetchPage);
		await list.reset();

		server.hold();
		const stale = list.loadMore();
		server.state.total = 2;
		const fresh = list.reset();
		server.release();
		await Promise.all([stale, fresh]);

		expect(list.items).toEqual([1, 2]);
		expect(list.hasMore).toBe(false);
	});

	it('forgets everything on clear, and ignores the request under way', async () => {
		const server = numbers(5, 2);
		const list = new PagedList(server.fetchPage);
		await list.reset();
		server.hold();
		const loading = list.loadMore();

		list.clear();
		server.release();
		await loading;

		expect(list.items).toEqual([]);
		expect(list.hasMore).toBe(false);
		expect(list.busy).toBe(false);
	});
});
