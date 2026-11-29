import { describe, expect, it, vi } from 'vitest';
import CommentService, { mayChange } from './comments.js';

const alice = { id: 'a', admin: false };
const admin = { id: 'z', admin: true };

describe('mayChange', () => {
	it('lets the author and an administrator change a comment, nobody else', () => {
		expect(mayChange(alice, { authorId: 'a' })).toBe(true);
		expect(mayChange(admin, { authorId: 'a' })).toBe(true);
		expect(mayChange({ id: 'b', admin: false }, { authorId: 'a' })).toBe(false);
		expect(mayChange(null, { authorId: 'a' })).toBe(false);
	});
});

describe('CommentService.countTracks', () => {
	it('asks by batches of 100 ids and merges the answers', async () => {
		const fetch = vi.fn(async (url: string) => {
			const ids = new URL(url, 'http://x').searchParams.getAll('ids');
			return Response.json(Object.fromEntries(ids.map((id) => [id, 1])));
		});
		const ids = Array.from({ length: 150 }, (_, i) => `t${i}`);

		const counts = await new CommentService(
			fetch as unknown as typeof globalThis.fetch
		).countTracks(ids);

		expect(fetch).toHaveBeenCalledTimes(2);
		expect(Object.keys(counts)).toHaveLength(150);
	});
});
