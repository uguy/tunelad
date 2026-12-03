import { describe, expect, it, vi } from 'vitest';
import ArtistService, {
	artistListParams,
	distinctArtists,
	formatYears,
	initials,
	needsInfo,
	parseMembers,
	profilePercent,
	shuffled
} from './artists.js';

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

describe('the Artists list helpers', () => {
	const query = { chip: 'all', name: '', instrument: '', sort: 'tracks' } as const;

	it('sends only what narrows the list', () => {
		expect(artistListParams(query).toString()).toBe('');
		expect(
			artistListParams({ ...query, chip: 'none', name: ' mc ', sort: 'name' }, 'c1').toString()
		).toBe('q=mc&kind=none&sort=name&after=c1');
		expect(artistListParams({ ...query, chip: 'needsInfo', instrument: 'flute' }).toString()).toBe(
			'instrument=flute&needsInfo=true'
		);
	});
	it('says what little known means and the profile share', () => {
		expect(needsInfo({ completeness: 0.4 })).toBe(true);
		expect(needsInfo({ completeness: 0.5 })).toBe(false);
		expect(needsInfo({})).toBe(true);
		expect(profilePercent({ completeness: 0.6 })).toBe(60);
	});
	it('makes initials, years and a shuffle', () => {
		expect(initials('Michael McGoldrick')).toBe('MM');
		expect(initials('altan')).toBe('A');
		expect(formatYears(2003, 2008)).toBe('2003 – 2008');
		expect(formatYears(2003, null)).toBe('from 2003');
		expect(formatYears(null, 2008)).toBe('until 2008');
		expect(formatYears()).toBe('');
		const items = [1, 2, 3, 4];
		expect(shuffled(items, () => 0)).toEqual([2, 3, 4, 1]);
		expect(items).toEqual([1, 2, 3, 4]);
	});
});
