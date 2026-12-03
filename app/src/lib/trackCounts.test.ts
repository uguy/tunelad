import { describe, expect, it, vi } from 'vitest';
import { MAX_COUNT_IDS, trackCounts } from './trackCounts.js';
import { TrackCounts } from './trackCounts.svelte.js';

const answering = (counts: (ids: string[]) => Record<string, number>) =>
	vi.fn(async (url: string) => {
		const ids = new URL(url, 'http://x').searchParams.getAll('id');
		return new Response(JSON.stringify(counts(ids)), { status: 200 });
	}) as unknown as typeof fetch;

describe('trackCounts', () => {
	it('asks once for the distinct ids with repeated id parameters', async () => {
		const fetch = answering((ids) => Object.fromEntries(ids.map((id) => [id, 2])));
		const counts = await trackCounts(fetch, 'tunes', ['a', 'b', 'a']);
		expect(counts).toEqual({ a: 2, b: 2 });
		expect(fetch).toHaveBeenCalledTimes(1);
		expect(vi.mocked(fetch).mock.calls[0][0]).toBe('/api/tunes/track-counts?id=a&id=b');
	});

	it('uses the sets endpoint for sets', async () => {
		const fetch = answering(() => ({ s: 0 }));
		await trackCounts(fetch, 'sets', ['s']);
		expect(vi.mocked(fetch).mock.calls[0][0]).toBe('/api/sets/track-counts?id=s');
	});

	it('splits more than 100 ids into calls of at most 100 and merges the answers', async () => {
		const ids = Array.from({ length: MAX_COUNT_IDS + 1 }, (_, i) => `id${i}`);
		const fetch = answering((chunk) => Object.fromEntries(chunk.map((id) => [id, 1])));
		const counts = await trackCounts(fetch, 'tunes', ids);
		expect(fetch).toHaveBeenCalledTimes(2);
		expect(Object.keys(counts ?? {})).toHaveLength(MAX_COUNT_IDS + 1);
	});

	it('makes no call without ids', async () => {
		const fetch = answering(() => ({}));
		expect(await trackCounts(fetch, 'tunes', [])).toEqual({});
		expect(fetch).not.toHaveBeenCalled();
	});

	it('gives null when a call is refused or fails', async () => {
		const refused = vi.fn(async () => new Response('', { status: 500 })) as unknown as typeof fetch;
		expect(await trackCounts(refused, 'tunes', ['a'])).toBeNull();
		const down = vi.fn(async () => {
			throw new TypeError('offline');
		}) as unknown as typeof fetch;
		expect(await trackCounts(down, 'tunes', ['a'])).toBeNull();
	});
});

describe('TrackCounts', () => {
	it('asks only for the ids not known yet', async () => {
		const ask = vi.fn(async (ids: string[]) => Object.fromEntries(ids.map((id) => [id, 1])));
		const counts = new TrackCounts(ask);
		await counts.load(['a', 'b']);
		await counts.load(['a', 'b', 'c']);
		expect(ask.mock.calls).toEqual([[['a', 'b']], [['c']]]);
		expect(counts.counts).toEqual({ a: 1, b: 1, c: 1 });
		expect(counts.any).toBe(true);
	});

	it('asks again for every id after invalidate', async () => {
		let n = 0;
		const ask = vi.fn(async (ids: string[]) => Object.fromEntries(ids.map((id) => [id, ++n])));
		const counts = new TrackCounts(ask);
		await counts.load(['a']);
		counts.invalidate();
		await counts.load(['a']);
		expect(counts.counts).toEqual({ a: 2 });
		await counts.load(['a']);
		expect(ask).toHaveBeenCalledTimes(2);
	});

	it('keeps what is known and shows nothing when the call fails', async () => {
		const ask = vi.fn(async () => null);
		const counts = new TrackCounts(ask);
		await counts.load(['a']);
		expect(counts.counts).toEqual({});
		expect(counts.any).toBe(false);
	});
});
