import { describe, expect, it, vi } from 'vitest';
import ArtistService, { distinctArtists, parseMembers } from './artists.js';

describe('distinctArtists', () => {
	it('lists each Artist once, in order of first appearance', () => {
		expect(
			distinctArtists([
				{ artistId: 'a', artist: 'Altan', artistKind: 'band' },
				{ artistId: 'b', artist: 'Paul Brock', artistKind: 'musician' },
				{ artistId: 'a', artist: 'Altan', artistKind: 'band' }
			])
		).toEqual([
			{ id: 'a', name: 'Altan', kind: 'band' },
			{ id: 'b', name: 'Paul Brock', kind: 'musician' }
		]);
	});
	it('skips Performances without an Artist and keeps unclassified ones', () => {
		expect(
			distinctArtists([
				{ artistId: null, artist: null },
				{ artistId: 'c', artist: 'Dervish' }
			])
		).toEqual([{ id: 'c', name: 'Dervish', kind: null }]);
		expect(distinctArtists([{}])).toEqual([]);
	});
});

describe('parseMembers', () => {
	it('splits on lines and semicolons and drops blanks', () => {
		expect(parseMembers('Mairéad;  Paul Brock\n\n ')).toEqual(['Mairéad', 'Paul Brock']);
	});
});

describe('ArtistService.suggest', () => {
	it('lists the names of the Artists matching the words', async () => {
		const fetchFunc = vi.fn(async () =>
			Response.json({ items: [{ name: 'Dervish' }, { name: 'Dervish Two' }], nextCursor: null })
		);

		const names = await new ArtistService(fetchFunc as unknown as typeof fetch).suggest(' Derv ');

		expect(names).toEqual(['Dervish', 'Dervish Two']);
		expect(fetchFunc.mock.calls[0]).toEqual(['/api/artists?q=Derv&limit=8', expect.anything()]);
	});

	it('gives none when the server fails, so the field still takes any text', async () => {
		const failing = vi.fn(async () => new Response(null, { status: 500 }));
		const broken = vi.fn(async () => {
			throw new Error('offline');
		});

		expect(await new ArtistService(failing as unknown as typeof fetch).suggest('x')).toEqual([]);
		expect(await new ArtistService(broken as unknown as typeof fetch).suggest('x')).toEqual([]);
	});
});
