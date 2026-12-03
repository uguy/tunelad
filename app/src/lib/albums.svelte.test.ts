import { describe, expect, it, vi } from 'vitest';
import {
	AlbumError,
	AlbumService,
	AlbumsState,
	audioBadge,
	audioOf,
	catalogueTracksOf,
	formatReleaseDate,
	formatTotalDuration,
	isBy,
	matchesAlbum,
	playAlbum,
	playableQueue,
	type Album
} from './albums.svelte.js';
import { PlayerState } from './player.svelte.js';
import type { LiveHandler } from './live.svelte.js';
import type { Track } from '../routes/tracks/Tracks.js';

const album = (id: string, title = id): Album => ({ id, title, artist: 'Dervish' });
const page = (items: Album[], nextCursor: string | null = null) => ({ items, nextCursor });
const track = (id: string, catalogue: boolean): Track => ({
	id,
	title: id,
	format: catalogue ? '' : 'MP3',
	catalogue
});

function server(respond: (method: string, path: string, body?: string) => Response) {
	const calls: string[] = [];
	const fetchFunc = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
		const method = init?.method ?? 'GET';
		calls.push(`${method} ${String(input)}`);
		return respond(method, String(input), init?.body as string | undefined);
	}) as unknown as typeof fetch;
	return { fetchFunc, calls };
}

describe('helpers', () => {
	it('writes a release date the same in every time zone', () => {
		expect(formatReleaseDate('1996-05-01', 'en-GB')).toBe('1 May 1996');
		expect(formatReleaseDate(null)).toBe('');
		expect(formatReleaseDate('not a date')).toBe('not a date');
	});

	it('writes a total length in minutes, and hours from an hour', () => {
		expect(formatTotalDuration(606)).toBe('10 min');
		expect(formatTotalDuration(20)).toBe('1 min');
		expect(formatTotalDuration(4320)).toBe('1 h 12 min');
		expect(formatTotalDuration(3600)).toBe('1 h 0 min');
		expect(formatTotalDuration(null)).toBe('');
		expect(formatTotalDuration(0)).toBe('');
	});

	it('picks the Catalogue Tracks of an album', () => {
		const tracks = [track('a', true), track('b', false), track('c', true)];
		expect(catalogueTracksOf({ tracks }).map((t) => t.id)).toEqual(['a', 'c']);
		expect(catalogueTracksOf({})).toEqual([]);
	});

	it('compares artists ignoring case and spaces', () => {
		expect(isBy(album('x'), ' dervish ')).toBe(true);
		expect(isBy(album('x'), 'Altan')).toBe(false);
	});
});

describe('audio of an album', () => {
	const counts = (trackCount: number, playableTrackCount: number) => ({
		trackCount,
		playableTrackCount
	});

	it('says how much of the album can be played', () => {
		expect(audioOf(counts(8, 8))).toBe('all');
		expect(audioOf(counts(8, 3))).toBe('some');
		expect(audioOf(counts(8, 0))).toBe('none');
		expect(audioOf(counts(0, 0))).toBe('none');
	});

	it('words the badge of a card', () => {
		expect(audioBadge(counts(8, 8))).toBeNull();
		expect(audioBadge(counts(8, 3))).toBe('3 of 8 with audio');
		expect(audioBadge(counts(8, 0))).toBe('No audio yet');
	});

	it('matches every word in the title or the artist, then the chip', () => {
		const arc = { title: 'Arc', artist: 'Michael McGoldrick', ...counts(4, 4) };
		expect(matchesAlbum(arc, '  arc  mcgold')).toBe(true);
		expect(matchesAlbum(arc, 'arc dervish')).toBe(false);
		expect(matchesAlbum(arc, '', 'complete')).toBe(true);
		expect(matchesAlbum(arc, '', 'missing')).toBe(false);
		expect(matchesAlbum({ ...arc, artist: undefined as unknown as string }, 'arc')).toBe(true);
	});

	it('queues the tracks with audio in album order, under the album artist', () => {
		const tracks = [track('a', false), track('b', true), { ...track('c', false), artist: 'Guest' }];

		const queue = playableQueue({ artist: 'Dervish', artistId: 'artist-1', tracks });

		expect(queue.map((t) => [t.id, t.artist, t.artistId])).toEqual([
			['a', 'Dervish', 'artist-1'],
			['c', 'Guest', 'artist-1']
		]);
	});
});

describe('playAlbum', () => {
	const whole = {
		artist: 'Dervish',
		artistId: 'artist-1',
		tracks: [track('a', true), track('b', false), track('c', false)]
	};
	const quiet = () => new PlayerState({ getItem: () => null, setItem: () => {} });

	it('queues the tracks with audio and plays the first', () => {
		const player = quiet();

		expect(playAlbum(whole, player)).toBe(true);

		expect(player.queue.map((t) => t.id)).toEqual(['b', 'c']);
		expect(player.source?.trackId).toBe('b');
		expect(player.paused).toBe(false);
	});

	it('plays again, not pauses, when the first track is the one playing', () => {
		const player = quiet();
		playAlbum(whole, player);

		playAlbum(whole, player);

		expect(player.source?.trackId).toBe('b');
		expect(player.paused).toBe(false);
	});

	it('changes nothing when no track has audio', () => {
		const player = quiet();

		expect(playAlbum({ ...whole, tracks: [track('a', true)] }, player)).toBe(false);

		expect(player.source).toBeNull();
		expect(player.queue).toEqual([]);
	});
});

describe('AlbumService', () => {
	it('searches with the query encoded', async () => {
		const { fetchFunc, calls } = server(() => Response.json(page([album('a')], 'c1')));
		const service = new AlbumService(fetchFunc);

		const found = await service.search(' end of the day ');
		await service.search('end of the day', 'c1');

		expect(found.items.map((a) => a.id)).toEqual(['a']);
		expect(found.nextCursor).toBe('c1');
		expect(calls).toEqual([
			'GET /api/albums/search?q=end%20of%20the%20day',
			'GET /api/albums/search?q=end%20of%20the%20day&after=c1'
		]);
	});

	it('creates an album, leaving an empty release date null', async () => {
		const { fetchFunc } = server((_, __, body) => {
			expect(JSON.parse(body ?? '')).toEqual({
				title: 'At the End of the Day',
				artist: 'Dervish',
				releaseDate: null
			});
			return Response.json(album('new'), { status: 201 });
		});

		const created = await new AlbumService(fetchFunc).create({
			title: ' At the End of the Day ',
			artist: 'Dervish ',
			releaseDate: ''
		});

		expect(created.id).toBe('new');
	});

	it('says what a refusal means', async () => {
		const { fetchFunc } = server(() => new Response(null, { status: 400 }));

		await expect(
			new AlbumService(fetchFunc).create({ title: '', artist: '' })
		).rejects.toBeInstanceOf(AlbumError);
		await expect(new AlbumService(fetchFunc).create({ title: '', artist: '' })).rejects.toThrow(
			'needs a title'
		);
	});

	it('has no album for a 404', async () => {
		const { fetchFunc } = server(() => new Response(null, { status: 404 }));

		expect(await new AlbumService(fetchFunc).get('none')).toBeNull();
	});

	it('lists the albums of a tune, none when it cannot be had', async () => {
		const ok = server(() => Response.json([album('a')]));
		expect(await new AlbumService(ok.fetchFunc).ofTune('t 1')).toHaveLength(1);
		expect(ok.calls).toEqual(['GET /api/tunes/t%201/albums']);

		const failing = server(() => new Response(null, { status: 500 }));
		expect(await new AlbumService(failing.fetchFunc).ofTune('t')).toEqual([]);
	});
});

describe('AlbumsState', () => {
	function fakeLive() {
		const handlers = new Map<string, LiveHandler>();
		const reconnected: (() => void)[] = [];
		return {
			handlers,
			reconnected,
			on: (type: string, handler: LiveHandler) => {
				handlers.set(type, handler);
				return () => handlers.delete(type);
			},
			onReconnect: (handler: () => void) => {
				reconnected.push(handler);
				return () => {};
			}
		};
	}

	const counted = (id: string, trackCount: number, playableTrackCount: number): Album => ({
		...album(id, id),
		trackCount,
		playableTrackCount
	});

	it('loads the first page of the albums with their counts', async () => {
		const { fetchFunc, calls } = server(() => Response.json(page([counted('a', 8, 3)])));
		const state = new AlbumsState(new AlbumService(fetchFunc), fakeLive());

		await state.load();

		expect(state.list.items.map((a) => a.id)).toEqual(['a']);
		expect(state.list.status).toBe('ready');
		expect(calls).toEqual(['GET /api/albums']);
	});

	it('loads more pages after the cursor', async () => {
		const { fetchFunc, calls } = server((_, path) =>
			Response.json(path.includes('after=c1') ? page([album('b')]) : page([album('a')], 'c1'))
		);
		const state = new AlbumsState(new AlbumService(fetchFunc), fakeLive());
		await state.load();

		await state.list.loadMore();

		expect(state.list.items.map((a) => a.id)).toEqual(['a', 'b']);
		expect(calls).toEqual(['GET /api/albums', 'GET /api/albums?after=c1']);
	});

	it('shows the loaded albums that match the words and the chip', async () => {
		const { fetchFunc } = server(() =>
			Response.json(
				page([
					{ ...counted('Arc', 4, 4), artist: 'Michael McGoldrick' },
					{ ...counted('Frankie Goes to Town', 8, 0), artist: 'Frankie Gavin' },
					{ ...counted('At First Light', 8, 3), artist: 'McGoldrick & Molloy' }
				])
			)
		);
		const state = new AlbumsState(new AlbumService(fetchFunc), fakeLive());
		await state.load();
		expect(state.filtering).toBe(false);
		expect(state.shown).toHaveLength(3);

		state.text = 'mcgoldrick';
		expect(state.shown.map((a) => a.id)).toEqual(['Arc', 'At First Light']);
		state.audio = 'missing';
		expect(state.shown.map((a) => a.id)).toEqual(['At First Light']);
		state.text = '';
		expect(state.shown.map((a) => a.id)).toEqual(['Frankie Goes to Town', 'At First Light']);
		state.audio = 'complete';
		expect(state.shown.map((a) => a.id)).toEqual(['Arc']);
		expect(state.filtering).toBe(true);
	});

	it('loads every remaining page while a filter is active, and only then', async () => {
		const { fetchFunc, calls } = server((_, path) =>
			Response.json(
				path.includes('after=c2')
					? page([album('c')])
					: path.includes('after=c1')
						? page([album('b')], 'c2')
						: page([album('a')], 'c1')
			)
		);
		const state = new AlbumsState(new AlbumService(fetchFunc), fakeLive());
		await state.load();

		await state.loadRemainingWhileFiltering();
		expect(calls).toEqual(['GET /api/albums']);

		state.audio = 'missing';
		await state.loadRemainingWhileFiltering();

		expect(state.list.items.map((a) => a.id)).toEqual(['a', 'b', 'c']);
		expect(state.list.hasMore).toBe(false);
	});

	it('reports a failure and keeps the albums shown', async () => {
		let fail = false;
		const { fetchFunc } = server(() =>
			fail ? new Response(null, { status: 500 }) : Response.json(page([album('a')]))
		);
		const state = new AlbumsState(new AlbumService(fetchFunc), fakeLive());
		await state.load();
		fail = true;

		await state.list.reload();

		expect(state.list.status).toBe('error');
		expect(state.list.items).toHaveLength(1);
	});

	it('refetches the loaded pages when an album changes', async () => {
		vi.useFakeTimers();
		const { fetchFunc, calls } = server(() => Response.json(page([])));
		const live = fakeLive();
		const state = new AlbumsState(new AlbumService(fetchFunc), live);
		await state.load();
		const stop = state.follow();

		live.handlers.get('album.changed')?.({ type: 'album.changed' });
		await vi.advanceTimersByTimeAsync(400);

		expect(calls).toEqual(['GET /api/albums', 'GET /api/albums']);
		stop();
		vi.useRealTimers();
	});
});

describe('AlbumService.addTracks', () => {
	it('posts the ids in order to the album', async () => {
		const { fetchFunc, calls } = server(() => new Response(null, { status: 204 }));
		let body = '';
		const spy = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
			body = String(init?.body);
			return fetchFunc(input, init);
		}) as unknown as typeof fetch;

		await new AlbumService(spy).addTracks('a/1', ['t2', 't1']);

		expect(calls).toEqual(['POST /api/albums/a%2F1/tracks']);
		expect(JSON.parse(body)).toEqual({ trackIds: ['t2', 't1'] });
	});

	it.each([
		[403, /may not change/],
		[404, /no longer exists/],
		[401, /Log in again/]
	])('explains a %i', async (status, message) => {
		const { fetchFunc } = server(() => new Response(null, { status }));

		const failure = new AlbumService(fetchFunc).addTracks('a', ['t']);

		await expect(failure).rejects.toThrow(message);
		await expect(failure).rejects.toBeInstanceOf(AlbumError);
	});
});

describe('AlbumService edits', () => {
	/** A server that records the request it gets, body and headers included. */
	function recording(status = 204, body?: unknown) {
		const seen: { method?: string; path?: string; body?: unknown; headers?: Headers } = {};
		const fetchFunc = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
			seen.method = init?.method;
			seen.path = String(input);
			seen.body = init?.body;
			seen.headers = new Headers(init?.headers);
			return body === undefined ? new Response(null, { status }) : Response.json(body, { status });
		}) as unknown as typeof fetch;
		return { fetchFunc, seen };
	}

	it('updates the details, trimmed, with an empty date and description cleared', async () => {
		const { fetchFunc, seen } = recording(200, album('a', 'Arc (2018)'));

		const updated = await new AlbumService(fetchFunc).update('a/1', {
			title: ' Arc (2018) ',
			artist: ' Michael McGoldrick',
			releaseDate: '',
			description: '  '
		});

		expect([seen.method, seen.path]).toEqual(['PUT', '/api/albums/a%2F1']);
		expect(JSON.parse(String(seen.body))).toEqual({
			title: 'Arc (2018)',
			artist: 'Michael McGoldrick',
			releaseDate: null,
			description: null
		});
		expect(updated.title).toBe('Arc (2018)');
	});

	it('explains a title already used by the artist', async () => {
		const { fetchFunc } = recording(409);

		await expect(
			new AlbumService(fetchFunc).update('a', { title: 'Arc', artist: 'x' })
		).rejects.toThrow(/Another album of that artist has that title/);
	});

	it('deletes the album', async () => {
		const { fetchFunc, seen } = recording();

		await new AlbumService(fetchFunc).delete('a');

		expect([seen.method, seen.path]).toEqual(['DELETE', '/api/albums/a']);
	});

	it('sends the image itself as the body of the cover, with its type', async () => {
		const { fetchFunc, seen } = recording();
		const image = new Blob([new Uint8Array([1, 2, 3])], { type: 'image/png' });

		await new AlbumService(fetchFunc).setCover('a', image);

		expect([seen.method, seen.path]).toEqual(['PUT', '/api/albums/a/cover']);
		expect(seen.body).toBe(image);
		expect(seen.headers?.get('Content-Type')).toBe('image/png');
	});

	it.each([
		[400, /JPEG, PNG or WebP/],
		[413, /larger than 2 MB/],
		[404, /no longer exists/]
	])('explains a %i for the cover', async (status, message) => {
		const { fetchFunc } = recording(status);

		await expect(
			new AlbumService(fetchFunc).setCover('a', new Blob(['x'], { type: 'image/png' }))
		).rejects.toThrow(message);
	});

	it('removes the cover', async () => {
		const { fetchFunc, seen } = recording();

		await new AlbumService(fetchFunc).removeCover('a');

		expect([seen.method, seen.path]).toEqual(['DELETE', '/api/albums/a/cover']);
	});

	it('sets the tracks in the order given', async () => {
		const { fetchFunc, seen } = recording();

		await new AlbumService(fetchFunc).setTracks('a', ['t3', 't1']);

		expect([seen.method, seen.path]).toEqual(['PUT', '/api/albums/a/tracks']);
		expect(JSON.parse(String(seen.body))).toEqual({ trackIds: ['t3', 't1'] });
	});

	it.each([
		[403, /may not add or remove/],
		[400, /cannot be arranged/],
		[401, /Log in again/]
	])('explains a %i for the arrangement', async (status, message) => {
		const { fetchFunc } = recording(status);

		await expect(new AlbumService(fetchFunc).setTracks('a', ['t'])).rejects.toThrow(message);
	});

	it('names the album in the default messages', async () => {
		const { fetchFunc } = recording(403);

		await expect(new AlbumService(fetchFunc).delete('a')).rejects.toThrow(
			'You may not change this album'
		);
		expect(new AlbumError(500).message).toBe('The server refused the request (500).');
	});
});
