import { expect } from '@playwright/test';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

// Shared by the e2e tests that play audio: real fixtures, served like GET /api/tracks/{id}/play does.
const fixture = (path) =>
	readFileSync(fileURLToPath(new URL(`../../server/src/test/resources/${path}`, import.meta.url)));
const MP3 = { body: fixture('mp3/Knees_Up.mp3'), type: 'audio/mpeg' }; // about 207 seconds

export const PEAKS = Array.from({ length: 200 }, (_, i) => 0.2 + 0.8 * Math.abs(Math.sin(i / 7)));

/** A track as the API returns it whole; `performances` are `[tuneName, startOffsetSeconds]` or full objects. */
export function track(id, title, extra = {}) {
	return {
		id,
		title,
		description: null,
		artist: null,
		album: null,
		format: 'MP3',
		tags: [],
		owner: { id: 'account-bob', displayName: 'Bob Smith' },
		durationSeconds: 207,
		...extra
	};
}

/** A performance of a resolved Tune. */
export const performance = (position, tuneName, startOffsetSeconds, extra = {}) => ({
	position,
	tuneId: `tune-${position}`,
	tuneName,
	danceType: 'reel',
	startOffsetSeconds,
	...extra
});

/**
 * Mocks the API calls a page that plays tracks makes. `tracks` are the whole tracks, found by id and listed by the
 * search; `waveforms` maps an id to its waveform (a flat PENDING one by default). Nobody is logged in unless `account`.
 */
export async function mockMedia(page, { tracks, waveforms = {}, account = null }) {
	await page.route('**/api/me', (route) =>
		account ? route.fulfill({ json: account }) : route.fulfill({ status: 401 })
	);
	await page.route('**/api/tracks/search*', (route) =>
		route.fulfill({ json: { items: tracks, nextCursor: null } })
	);
	await page.route('**/api/tracks/comment-counts*', (route) => route.fulfill({ json: {} }));
	await page.route(/\/api\/tracks\/[^/?]+$/, (route) => {
		const found = tracks.find((t) => route.request().url().endsWith(`/${t.id}`));
		return found ? route.fulfill({ json: found }) : route.fulfill({ status: 404 });
	});
	await page.route('**/api/tracks/*/comments', (route) => route.fulfill({ json: [] }));
	await page.route('**/api/tracks/*/waveform', (route) => {
		const id = new URL(route.request().url()).pathname.split('/')[3];
		return route.fulfill({ json: waveforms[id] ?? { status: 'PENDING', peaks: [] } });
	});
	await page.route('**/api/tracks/*/play', (route) => {
		const { body, type } = MP3;
		const range = /^bytes=(\d*)-(\d*)$/.exec(route.request().headers()['range'] ?? '');
		const headers = { 'Content-Type': type, 'Accept-Ranges': 'bytes' };
		if (!range) return route.fulfill({ status: 200, headers, body });
		const first = range[1] ? Number(range[1]) : body.length - Number(range[2]);
		const last =
			range[1] && range[2] ? Math.min(Number(range[2]), body.length - 1) : body.length - 1;
		return route.fulfill({
			status: 206,
			headers: { ...headers, 'Content-Range': `bytes ${first}-${last}/${body.length}` },
			body: body.subarray(first, last + 1)
		});
	});
}

export const audio = (page) => page.locator('#player');
export const audioTime = (page) => audio(page).evaluate((a) => a.currentTime);
/** Waits until the loaded audio's duration is known, so it can be seeked. */
export const metadataLoaded = (page) =>
	expect.poll(() => audio(page).evaluate((a) => a.readyState)).toBeGreaterThanOrEqual(1);
