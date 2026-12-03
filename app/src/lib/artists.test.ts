import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import ArtistService, {
	type ArtistError,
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

describe('ArtistService edits', () => {
	beforeEach(() => {
		vi.stubGlobal('document', { cookie: '' });
	});
	afterEach(() => {
		vi.unstubAllGlobals();
	});
	const answer = () => Response.json({ id: 'a', name: 'A', members: [], bands: [] });
	const setup = (response: () => Response = answer) => {
		const fetchFunc = vi.fn<(url: string, init?: RequestInit) => Promise<Response>>(async () =>
			response()
		);
		return { fetchFunc, service: new ArtistService(fetchFunc as unknown as typeof fetch) };
	};
	const sent = (fetchFunc: ReturnType<typeof setup>['fetchFunc']) => {
		const [url, init] = fetchFunc.mock.calls[0];
		return { url, method: init?.method, body: init?.body && JSON.parse(init.body as string) };
	};

	it('renames with PUT /name', async () => {
		const { fetchFunc, service } = setup();
		await service.rename('a/b', 'Lúnasa');
		expect(sent(fetchFunc)).toEqual({
			url: '/api/artists/a%2Fb/name',
			method: 'PUT',
			body: { name: 'Lúnasa' }
		});
	});

	it('sends the chosen kind, null to unclassify', async () => {
		const { fetchFunc, service } = setup();
		await service.setKind('a', null);
		expect(sent(fetchFunc).body).toEqual({ kind: null });
	});

	it('sends the profile with blanks as null', async () => {
		const { fetchFunc, service } = setup();
		await service.setProfile('a', {
			origin: ' ',
			activeSince: 1990,
			instruments: ['flute'],
			bio: '',
			website: ' https://x.example '
		});
		expect(sent(fetchFunc)).toEqual({
			url: '/api/artists/a/profile',
			method: 'PUT',
			body: {
				origin: null,
				activeSince: 1990,
				instruments: ['flute'],
				bio: null,
				website: 'https://x.example'
			}
		});
	});

	it('sends members and bands with their years', async () => {
		const { fetchFunc, service } = setup();
		await service.setMembers('a', ['Paul', { name: ' Mike ', from: 2003, until: 2008 }]);
		expect(sent(fetchFunc).body).toEqual({
			members: ['Paul', { name: 'Mike', from: 2003, until: 2008 }]
		});
		const second = setup();
		await second.service.setBands('a', [{ name: 'Lúnasa', from: 2003 }]);
		expect(sent(second.fetchFunc)).toEqual({
			url: '/api/artists/a/bands',
			method: 'PUT',
			body: { bands: [{ name: 'Lúnasa', from: 2003, until: null }] }
		});
	});

	it('sends the photo as the raw body with its type, and removes it with DELETE', async () => {
		const { fetchFunc, service } = setup(() => new Response(null, { status: 204 }));
		const image = new Blob(['x'], { type: 'image/png' });
		await service.setPhoto('a', image);
		const [url, init] = fetchFunc.mock.calls[0];
		expect(url).toBe('/api/artists/a/photo');
		expect(init?.method).toBe('PUT');
		expect(init?.body).toBe(image);
		expect((init?.headers as Record<string, string>)['Content-Type']).toBe('image/png');
		await service.removePhoto('a');
		expect(fetchFunc.mock.calls[1][1]?.method).toBe('DELETE');
	});

	it('says which field a refusal belongs to', async () => {
		const refuse = (status: number) => setup(() => new Response(null, { status }));
		const error = async (call: Promise<unknown>) =>
			(await call.catch((e: ArtistError) => e)) as ArtistError;

		let e = await error(refuse(409).service.rename('a', 'x'));
		expect(e).toMatchObject({ status: 409, field: 'name' });
		expect(e.message).toBe('Another artist already has this name.');
		e = await error(refuse(409).service.setKind('a', 'musician'));
		expect(e).toMatchObject({ status: 409, field: 'kind' });
		e = await error(
			refuse(400).service.setProfile('a', {
				origin: '',
				activeSince: null,
				instruments: [],
				bio: '',
				website: 'ftp://x'
			})
		);
		expect(e).toMatchObject({ status: 400, field: 'website' });
		e = await error(
			refuse(400).service.setProfile('a', {
				origin: '',
				activeSince: 3,
				instruments: [],
				bio: '',
				website: ''
			})
		);
		expect(e).toMatchObject({ status: 400, field: 'activeSince' });
		e = await error(refuse(400).service.setMembers('a', []));
		expect(e).toMatchObject({ status: 400, field: 'members' });
		e = await error(refuse(409).service.setBands('a', []));
		expect(e).toMatchObject({ status: 409, field: 'bands' });
		e = await error(refuse(413).service.setPhoto('a', new Blob(['x'], { type: 'image/png' })));
		expect(e).toMatchObject({ status: 413, field: 'photo' });
		expect(e.message).toBe('The image is larger than 2 MB.');
		e = await error(refuse(404).service.rename('a', 'x'));
		expect(e.message).toBe('This artist no longer exists.');
	});
});
