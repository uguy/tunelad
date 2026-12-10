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
		const layout = { type: 'Stack', props: {}, children: [] };
		expect(
			(
				await new ExploreState(
					answer(200, { id: 'a', title: 'A', description: '', layout })
				).dashboard('a')
			)?.layout
		).toEqual(layout);
		expect(await new ExploreState(answer(404)).dashboard('nope')).toBeNull();
	});

	it('forgets the answer on clear()', async () => {
		const state = new ExploreState(answer(200, []));
		await state.list();
		state.clear();
		expect(state.available).toBeUndefined();
	});
});
