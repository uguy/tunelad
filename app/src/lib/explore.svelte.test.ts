import { describe, expect, it } from 'vitest';
import { ExploreState } from './explore.svelte.js';

const answer = (status: number, body?: unknown) =>
	(async () =>
		body === undefined
			? new Response(null, { status })
			: Response.json(body, { status })) as typeof fetch;

describe('ExploreState', () => {
	it('is available when the Dashboards can be listed', async () => {
		const state = new ExploreState(answer(200, [{ id: 'a', title: 'A', description: 'd' }]));
		expect(state.available).toBeUndefined();

		expect(await state.list()).toHaveLength(1);
		expect(state.available).toBe(true);
	});

	it('is unavailable, without an error, on 404 and on 401', async () => {
		for (const status of [404, 401]) {
			const state = new ExploreState(answer(status));
			expect(await state.list()).toEqual([]);
			expect(state.available).toBe(false);
		}
	});

	it('throws when the server fails, and check() keeps the answer as it was', async () => {
		const state = new ExploreState(answer(500));
		await expect(state.list()).rejects.toThrow('500');
		await state.check();
		expect(state.available).toBeUndefined();
	});

	it('reads a Dashboard, or null for an unknown id', async () => {
		const program = 'root = Stack([])';
		expect(
			(
				await new ExploreState(
					answer(200, { id: 'a', title: 'A', description: '', program })
				).dashboard('a')
			)?.program
		).toBe(program);
		expect(await new ExploreState(answer(404)).dashboard('nope')).toBeNull();
	});

	it('forgets the answer on clear()', async () => {
		const state = new ExploreState(answer(200, []));
		await state.list();
		state.clear();
		expect(state.available).toBeUndefined();
	});

	describe('toolProvider', () => {
		const recording = (response: () => Response) => {
			const urls: string[] = [];
			const fetcher = (async (url: string) => {
				urls.push(url);
				return response();
			}) as unknown as typeof fetch;
			return { urls, state: new ExploreState(fetcher) };
		};

		it('has a function for each query of tools.json', () => {
			const { state } = recording(() => Response.json([]));
			expect(Object.keys(state.toolProvider())).toContain('dance_types');
		});

		it('sends the arguments as flat query parameters, without the absent ones', async () => {
			const { urls, state } = recording(() => Response.json([{ a: 1 }]));
			const rows = await state
				.toolProvider()
				.dance_types({ limit: 5, kind: 'jig', skip: null, none: undefined });
			expect(rows).toEqual([{ a: 1 }]);
			expect(urls).toEqual(['/api/explore/queries/dance_types?limit=5&kind=jig']);
			await state.toolProvider().dance_types({});
			expect(urls[1]).toBe('/api/explore/queries/dance_types');
		});

		it('maps the failures to readable messages', async () => {
			const failing = (status: number, headers?: HeadersInit) =>
				recording(() => new Response(null, { status, headers }))
					.state.toolProvider()
					.dance_types({});
			await expect(failing(429, { 'Retry-After': '12' })).rejects.toThrow('retry after 12 s');
			await expect(failing(429)).rejects.toThrow('Too many requests');
			await expect(failing(400)).rejects.toThrow('not valid');
			await expect(failing(404)).rejects.toThrow('does not exist');
			await expect(failing(401)).rejects.toThrow('log in');
			await expect(failing(500)).rejects.toThrow('(500)');
			const down = new ExploreState((async () => {
				throw new TypeError('network');
			}) as typeof fetch);
			await expect(down.toolProvider().dance_types({})).rejects.toThrow('could not be reached');
		});
	});
});
