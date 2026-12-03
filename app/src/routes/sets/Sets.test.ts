import { describe, expect, it } from 'vitest';
import SetService, { setErrorMessage, setTitle } from './Sets.js';

describe('setTitle', () => {
	it('lists the tunes in order', () => {
		expect(
			setTitle({
				id: 's',
				tunes: [
					{ id: '1', name: "Cooley's", danceType: 'reel' },
					{ id: '2', name: 'The Kesh', danceType: 'jig' }
				]
			})
		).toBe("Cooley's, The Kesh");
	});
});

describe('setErrorMessage', () => {
	it('explains the refusals', () => {
		expect(setErrorMessage(400)).toMatch(/one to 20/);
		expect(setErrorMessage(401)).toMatch(/Log in/);
		expect(setErrorMessage(500)).toMatch(/500/);
	});
});

describe('SetService.findAll', () => {
	it('sends the tune filter and the cursor, and answers the page', async () => {
		const calls: string[] = [];
		const fetchFunc = (async (input: RequestInfo | URL) => {
			calls.push(String(input));
			return Response.json({ items: [], nextCursor: 'c2' });
		}) as typeof fetch;

		const page = await new SetService(fetchFunc).findAll('t 1', 'c1');

		expect(page).toEqual({ items: [], nextCursor: 'c2' });
		expect(calls).toEqual(['/api/sets?after=c1&tuneId=t+1']);
	});
});

describe('SetService.trackCounts', () => {
	it('gets the counts of the ids from the endpoint, null when it fails', async () => {
		const urls: string[] = [];
		const fetch = (async (url: string) => {
			urls.push(url);
			return Response.json({ s: 2 });
		}) as unknown as typeof globalThis.fetch;
		expect(await new SetService(fetch).trackCounts(['s'])).toEqual({ s: 2 });
		expect(urls).toEqual(['/api/sets/track-counts?id=s']);

		const refused = (async () =>
			new Response('', { status: 500 })) as unknown as typeof globalThis.fetch;
		expect(await new SetService(refused).trackCounts(['s'])).toBeNull();
	});
});
