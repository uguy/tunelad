import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import TrackService, {
	checkFile,
	MAX_FILE_SIZE,
	progressFraction,
	uploadErrorMessage
} from './Tracks.js';

describe('checkFile', () => {
	it('accepts each supported extension, whatever its case', () => {
		for (const name of [
			'a.mp3',
			'a.m4a',
			'a.ogg',
			'a.flac',
			'a.wav',
			'a.wma',
			'A.WMA',
			'A.FLAC',
			'my.live.tune.Mp3'
		]) {
			expect(checkFile({ name, size: 1000 }), name).toBeUndefined();
		}
	});

	it('refuses an unsupported file with the 415 message', () => {
		for (const name of ['notes.txt', 'tune', 'tune.', 'tune.mp3.zip']) {
			expect(checkFile({ name, size: 1000 }), name).toBe(uploadErrorMessage(415));
		}
	});

	it('accepts a file of exactly 100 MB and refuses one byte more with the 413 message', () => {
		expect(MAX_FILE_SIZE).toBe(104_857_600);
		expect(checkFile({ name: 'big.wav', size: MAX_FILE_SIZE })).toBeUndefined();
		expect(checkFile({ name: 'big.wav', size: MAX_FILE_SIZE + 1 })).toBe(uploadErrorMessage(413));
	});
});

describe('uploadErrorMessage', () => {
	it('explains each refusal', () => {
		expect(uploadErrorMessage(413)).toContain('100 MB');
		expect(uploadErrorMessage(415)).toContain('mp3, m4a, ogg, flac, wav or wma');
		expect(uploadErrorMessage(400)).toContain('set or the performances');
		expect(uploadErrorMessage(401)).toContain('Log in again');
		expect(uploadErrorMessage(403)).toContain('may not upload');
		expect(uploadErrorMessage(0)).toContain('connection was lost');
		expect(uploadErrorMessage(500)).toBe('The server could not store the track (500). Try again.');
	});
});

describe('progressFraction', () => {
	it('is the share sent so far', () => {
		expect(progressFraction(0, 200)).toBe(0);
		expect(progressFraction(50, 200)).toBe(0.25);
		expect(progressFraction(200, 200)).toBe(1);
	});

	it('stays between 0 and 1', () => {
		expect(progressFraction(300, 200)).toBe(1);
		expect(progressFraction(-1, 200)).toBe(0);
	});

	it('is 0 when the total is unknown', () => {
		expect(progressFraction(50, 0)).toBe(0);
		expect(progressFraction(50, 200, false)).toBe(0);
	});
});

describe('TrackService.findWaveform', () => {
	const ready = { status: 'READY', peaks: [0.5, 1] };

	it('returns the waveform of the track', async () => {
		let url = '';
		const service = new TrackService(async (input) => {
			url = String(input);
			return Response.json(ready);
		});

		expect(await service.findWaveform('track 1')).toEqual(ready);
		expect(url).toBe('/api/tracks/track%201/waveform');
	});

	it('returns null for an unknown track or a failed request', async () => {
		expect(
			await new TrackService(async () => new Response(null, { status: 404 })).findWaveform('x')
		).toBeNull();
		expect(
			await new TrackService(async () => {
				throw new TypeError('network down');
			}).findWaveform('x')
		).toBeNull();
	});
});

describe('TrackService.findAudio', () => {
	it('returns the state of the track audio', async () => {
		let url = '';
		const service = new TrackService(async (input) => {
			url = String(input);
			return Response.json({ status: 'PENDING' });
		});

		expect(await service.findAudio('track 1')).toEqual({ status: 'PENDING' });
		expect(url).toBe('/api/tracks/track%201/audio');
	});

	it('returns null for an unknown track or a failed request', async () => {
		expect(
			await new TrackService(async () => new Response(null, { status: 404 })).findAudio('x')
		).toBeNull();
		expect(
			await new TrackService(async () => {
				throw new TypeError('network down');
			}).findAudio('x')
		).toBeNull();
	});
});

describe('TrackService.findOne', () => {
	it('returns the track, or null when there is none', async () => {
		const track = { id: 'track-1', title: 'Knees Up' };
		expect(await new TrackService(async () => Response.json(track)).findOne('track-1')).toEqual(
			track
		);
		expect(
			await new TrackService(async () => new Response(null, { status: 404 })).findOne('x')
		).toBeNull();
	});
});

describe('TrackService.findOne identificationFailed', () => {
	it('keeps the failed flag of the Track whole', async () => {
		const track = { id: 'track-1', title: 'Knees Up', identificationFailed: true };
		expect(
			(await new TrackService(async () => Response.json(track)).findOne('track-1'))
				?.identificationFailed
		).toBe(true);
	});
});

describe('TrackService.identify', () => {
	it('posts to the identification of the Track and throws when refused', async () => {
		vi.stubGlobal('document', { cookie: '' });
		const fetch = vi.fn(async () => new Response(null, { status: 202 }));
		await new TrackService(fetch as unknown as typeof globalThis.fetch).identify('track 1');
		expect(fetch).toHaveBeenCalledWith(
			'/api/tracks/track%201/identification',
			expect.objectContaining({ method: 'POST' })
		);
		await expect(
			new TrackService(async () => new Response(null, { status: 403 })).identify('track-1')
		).rejects.toThrow();
		vi.unstubAllGlobals();
	});
});

describe('TrackService.findAll', () => {
	const KNEES_UP = { id: 'track-1', title: 'Knees Up', description: 'A reel', format: 'MP3' };

	it('searches with the query and returns the page', async () => {
		const requested: string[] = [];
		const service = new TrackService(async (input) => {
			requested.push(String(input));
			return Response.json({ items: [KNEES_UP], nextCursor: 'next' });
		});

		expect(await service.findAll('rain & tin')).toEqual({ items: [KNEES_UP], nextCursor: 'next' });
		expect(requested).toEqual(['/api/tracks/search?q=rain+%26+tin']);
	});

	it('asks for the page after the cursor', async () => {
		const requested: string[] = [];
		const service = new TrackService(async (input) => {
			requested.push(String(input));
			return Response.json({ items: [], nextCursor: null });
		});

		await service.findAll('', 'abc');

		expect(requested).toEqual(['/api/tracks/search?q=&after=abc']);
	});

	it('throws when the server refuses', async () => {
		const service = new TrackService(async () => new Response(null, { status: 500 }));

		await expect(service.findAll('')).rejects.toThrow();
	});

	it('throws when the server cannot be reached', async () => {
		const service = new TrackService(async () => {
			throw new TypeError('network down');
		});

		await expect(service.findAll('')).rejects.toThrow();
	});
});

describe('TrackService.findFavourites', () => {
	it('asks for the favourites page after the cursor', async () => {
		const requested: string[] = [];
		const service = new TrackService(async (input) => {
			requested.push(String(input));
			return Response.json({ items: [], nextCursor: null });
		});

		await service.findFavourites();
		await service.findFavourites('abc');

		expect(requested).toEqual(['/api/me/favourites', '/api/me/favourites?after=abc']);
	});
});

describe('TrackService.findReview', () => {
	it('asks for the tracks to review after the cursor', async () => {
		const requested: string[] = [];
		const service = new TrackService(async (input) => {
			requested.push(String(input));
			return Response.json({ items: [], nextCursor: null });
		});

		await service.findReview();
		await service.findReview('abc');

		expect(requested).toEqual(['/api/tracks?review=true', '/api/tracks?review=true&after=abc']);
	});

	it('throws when the server refuses', async () => {
		const service = new TrackService(async () => new Response(null, { status: 500 }));

		await expect(service.findReview()).rejects.toThrow();
	});
});

describe('setArtist', () => {
	// The API client reads the CSRF cookie, and the server project has no document
	beforeEach(() => vi.stubGlobal('document', { cookie: '' }));
	afterEach(() => vi.unstubAllGlobals());

	it('patches the tracks with the artist', async () => {
		const fetchFunc = vi.fn(async () => new Response(null, { status: 204 }));

		await new TrackService(fetchFunc as unknown as typeof fetch).setArtist(['a', 'b'], 'Dervish');

		const [url, init] = fetchFunc.mock.calls[0] as unknown as [string, RequestInit];
		expect(url).toBe('/api/tracks');
		expect(init.method).toBe('PATCH');
		expect(JSON.parse(String(init.body))).toEqual({ trackIds: ['a', 'b'], artist: 'Dervish' });
	});

	it('throws a TrackChangeError carrying the status when refused', async () => {
		const fetchFunc = vi.fn(async () => new Response(null, { status: 403 }));

		await expect(
			new TrackService(fetchFunc as unknown as typeof fetch).setArtist(['a'], 'Dervish')
		).rejects.toMatchObject({ status: 403 });
	});
});
