import { describe, expect, it, vi } from 'vitest';
import TuneService, { parseAliases, parseSourceId, TuneError, tuneErrorMessage } from './Tunes.js';

describe('parseAliases', () => {
	it('splits on lines and semicolons and drops blanks', () => {
		expect(parseAliases('Kesh Jig; The Kesh \n\n  Kesh  ')).toEqual([
			'Kesh Jig',
			'The Kesh',
			'Kesh'
		]);
	});
	it('is empty for blank text', () => {
		expect(parseAliases('  \n ')).toEqual([]);
	});
});

describe('parseSourceId', () => {
	it('reads a number', () => {
		expect(parseSourceId(' 27 ')).toBe(27);
	});
	it('reads a thesession.org tune URL', () => {
		expect(parseSourceId('https://thesession.org/tunes/27#setting27')).toBe(27);
	});
	it('refuses anything else', () => {
		expect(parseSourceId('cooleys')).toBeNull();
		expect(parseSourceId('')).toBeNull();
	});
});

describe('tuneErrorMessage', () => {
	it('explains the refusals', () => {
		expect(tuneErrorMessage(404)).toMatch(/does not know/);
		expect(tuneErrorMessage(502)).toMatch(/could not be reached/);
		expect(tuneErrorMessage(500)).toMatch(/500/);
	});
});

describe('TuneService.tracks', () => {
	const track = {
		id: 't1',
		title: 'Kesh set',
		startOffsetSeconds: 95,
		catalogue: false
	};

	it('reads the first page, then the next one after its cursor', async () => {
		const urls: string[] = [];
		const fetch = vi.fn(async (input: RequestInfo | URL) => {
			urls.push(String(input));
			return Response.json({ items: [track], nextCursor: urls.length === 1 ? 'c1' : null });
		}) as unknown as typeof globalThis.fetch;
		const service = new TuneService(fetch);

		const first = await service.tracks('tune 1');
		const second = await service.tracks('tune 1', first.nextCursor);

		expect(urls).toEqual(['/api/tunes/tune%201/tracks?', '/api/tunes/tune%201/tracks?after=c1']);
		expect(first.items).toEqual([track]);
		expect(second.nextCursor).toBeNull();
	});

	it('fails with the status when the server refuses', async () => {
		const fetch = vi.fn(
			async () => new Response(null, { status: 400 })
		) as unknown as typeof globalThis.fetch;

		await expect(new TuneService(fetch).tracks('x', 'garbage')).rejects.toMatchObject({
			status: 400
		});
		await expect(new TuneService(fetch).tracks('x')).rejects.toBeInstanceOf(TuneError);
	});
});

describe('TuneService.trackCounts', () => {
	it('gets the counts of the ids from the endpoint, null when it fails', async () => {
		const urls: string[] = [];
		const fetch = (async (url: string) => {
			urls.push(url);
			return Response.json({ a: 3, b: 0 });
		}) as unknown as typeof globalThis.fetch;
		expect(await new TuneService(fetch).trackCounts(['a', 'b'])).toEqual({ a: 3, b: 0 });
		expect(urls).toEqual(['/api/tunes/track-counts?id=a&id=b']);

		const refused = (async () =>
			new Response('', { status: 500 })) as unknown as typeof globalThis.fetch;
		expect(await new TuneService(refused).trackCounts(['a', 'b'])).toBeNull();
	});
});
