import { expect, test } from '@playwright/test';
import { emit, fakeLiveStream } from './live-stream.js';
import {
	PEAKS,
	audio,
	audioTime,
	metadataLoaded,
	mockMedia,
	performance,
	track
} from './media-api.js';

// UI-only tests of the Track page (track spec: A Track has its own page, The Track page leads to its Set) and of
// seeking from it (media spec): the REST API is mocked with page.route, serving a real audio fixture of about 207 s.
const SET = {
	id: 'set-1',
	tunes: [
		{ id: 'tune-1', name: 'Drowsy Maggie', danceType: 'reel' },
		{ id: 'tune-2', name: 'The Rakes of Kildare', danceType: 'reel' }
	]
};
const KNEES_UP = track('track-1', 'Knees Up', {
	description: 'A pair of reels',
	artist: 'Dervish',
	artistId: 'artist-1',
	album: 'Playing with Fire',
	albumId: 'album-1',
	tags: ['reel', 'flute'],
	set: SET,
	performances: [
		performance(1, 'Drowsy Maggie', 0, { key: 'Em' }),
		performance(2, 'The Rakes of Kildare', 124, { key: 'D', abc: 'X:1\nK:D\nDEFG|' })
	]
});
const REEL = track('track-2', 'Reel', {
	durationSeconds: 100,
	performances: [performance(1, 'The Kesh', 0)]
});
const UNRESOLVED = track('track-3', 'Half Known', {
	performances: [
		performance(1, 'Drowsy Maggie', 0),
		{
			position: 2,
			tuneId: null,
			tuneName: null,
			listedName: 'Mystery Reel',
			startOffsetSeconds: 60
		}
	]
});
const WAVEFORMS = {
	'track-1': { status: 'READY', peaks: PEAKS },
	'track-3': { status: 'READY', peaks: PEAKS }
};
const ALICE = { id: 'account-alice', displayName: 'Alice Liddell', admin: false };

const playerBar = (page) => page.getByRole('region', { name: 'player' });
const pageWaveform = (page) => page.getByTestId('track-waveform').getByRole('slider');

/** Follows a link inside the app, as a click does, so that the player keeps playing. */
const navigate = (page, path) =>
	page.evaluate((href) => {
		const link = document.createElement('a');
		link.href = href;
		document.body.append(link);
		link.click();
		link.remove();
	}, path);

async function open(page, id, { account = null, waveforms = WAVEFORMS } = {}) {
	await fakeLiveStream(page);
	await mockMedia(page, { tracks: [KNEES_UP, REEL, UNRESOLVED], waveforms, account });
	await page.goto(`/tracks/${id}`);
}

test.describe('content', () => {
	test('the header, the waveform with a marker per Performance and the Tunes', async ({ page }) => {
		await open(page, 'track-1');

		await expect(page.getByRole('heading', { level: 1, name: 'Knees Up' })).toBeVisible();
		await expect(page.getByRole('link', { name: 'Dervish' })).toHaveAttribute(
			'href',
			'/artists/artist-1'
		);
		await expect(page.getByRole('link', { name: 'Playing with Fire' })).toHaveAttribute(
			'href',
			'/albums/album-1'
		);
		await expect(page.getByTestId('track-set')).toContainText(
			'Drowsy Maggie, The Rakes of Kildare'
		);
		await expect(page.getByTestId('track-waveform').getByTestId('waveform')).toBeVisible();
		await expect(page.getByTestId('track-waveform').getByTestId('tick')).toHaveCount(2);
		const markers = page.getByTestId('marker');
		await expect(markers).toHaveCount(2);
		await expect(markers.nth(1)).toHaveAccessibleName('Play The Rakes of Kildare from 2:04');
		await expect(page.getByTestId('performance')).toHaveCount(2);
		await expect(
			page.getByRole('link', { name: 'Drowsy Maggie', exact: true }).first()
		).toHaveAttribute('href', '/tunes/tune-1');
	});

	test('sections are h2 under the h1', async ({ page }) => {
		await open(page, 'track-1');

		await expect(page.getByRole('heading', { level: 1 })).toHaveCount(1);
		await expect(
			page.getByRole('heading', { level: 2, name: 'Tunes in this track' })
		).toBeVisible();
		await expect(page.getByRole('heading', { level: 2, name: /Comments/ })).toBeVisible();
		await expect(page.getByRole('heading', { level: 3 })).toHaveCount(0);
	});

	test('an unknown id says Track not found', async ({ page }) => {
		await open(page, 'unknown');

		await expect(page.getByRole('heading', { level: 1, name: 'Track not found' })).toBeVisible();
	});

	test('a pending waveform shows a flat placeholder, then the waveform once announced', async ({
		page
	}) => {
		const waveforms = { ...WAVEFORMS, 'track-1': { status: 'PENDING', peaks: [] } };
		await open(page, 'track-1', { waveforms });
		await expect(
			page.getByTestId('track-waveform').getByTestId('waveform-placeholder')
		).toBeVisible();

		waveforms['track-1'] = { status: 'READY', peaks: PEAKS };
		await emit(page, 'waveform.computed', 'track-1');

		await expect(page.getByTestId('track-waveform').getByTestId('waveform')).toBeVisible();
	});

	test('Transcriptions are behind a toggle', async ({ page }) => {
		await open(page, 'track-1');
		const toggle = page.getByRole('button', { name: 'Transcriptions' });
		await expect(toggle).toHaveAttribute('aria-expanded', 'false');
		await expect(page.locator('#track-sheets')).toHaveCount(0);

		await toggle.click();

		await expect(toggle).toHaveAttribute('aria-expanded', 'true');
		await expect(page.locator('#track-sheets')).toBeVisible();
	});

	test('Favourite and Playlist are for a logged-in visitor', async ({ page }) => {
		await open(page, 'track-1', { account: ALICE });
		await page.route('**/api/me/favourites*', (route) =>
			route.fulfill({ json: { items: [], nextCursor: null } })
		);

		await expect(page.getByRole('button', { name: 'Add Knees Up to favourites' })).toBeVisible();
		await expect(page.getByRole('button', { name: 'Add Knees Up to a playlist' })).toBeVisible();
	});

	test('Favourite and Playlist are absent for an anonymous visitor', async ({ page }) => {
		await open(page, 'track-1');

		await expect(page.getByRole('heading', { level: 1, name: 'Knees Up' })).toBeVisible();
		await expect(page.getByRole('button', { name: 'Add Knees Up to favourites' })).toHaveCount(0);
	});

	test('the Tunes link to the Tune page and to the Sets with this tune', async ({ page }) => {
		await open(page, 'track-1');

		const link = page.getByRole('link', { name: 'Sets with this tune The Rakes of Kildare' });
		await expect(link).toHaveAttribute('href', '/sets?tuneId=tune-2');
		await link.click();

		await expect(page).toHaveURL(/\/sets\?tuneId=tune-2$/);
	});
});

test.describe('the Set', () => {
	test('Open set leads to the Track’s Set', async ({ page }) => {
		await page.route('**/api/sets/set-1', (route) => route.fulfill({ json: SET }));
		await open(page, 'track-1');

		await page.getByRole('link', { name: 'Open set' }).click();

		await expect(page).toHaveURL(/\/sets\/set-1$/);
	});

	test('Open set is disabled with its reason while a Performance is unresolved', async ({
		page
	}) => {
		await open(page, 'track-3');

		const button = page.getByRole('button', { name: 'Open set' });
		await expect(button).toBeDisabled();
		await expect(button).toHaveAccessibleDescription('Resolve every tune to get a set');
		await expect(page.getByRole('link', { name: 'Open set' })).toHaveCount(0);
		// Nothing is created from the page
		const writes = [];
		page.on('request', (request) => request.method() !== 'GET' && writes.push(request.url()));
		await page.waitForTimeout(300);
		expect(writes).toEqual([]);
	});
});

test.describe('playing from the page', () => {
	test('Play starts the Track and the button turns to Pause', async ({ page }) => {
		await open(page, 'track-1');

		await page.getByRole('button', { name: 'Play Knees Up' }).click();

		await expect(audio(page)).toHaveAttribute('src', '/api/tracks/track-1/play');
		await expect(page.getByRole('button', { name: 'Pause Knees Up' })).toBeVisible();
	});

	test('play from an offset is named by Tune and time', async ({ page }) => {
		await open(page, 'track-1');

		await page.getByRole('button', { name: 'Play The Rakes of Kildare from 2:04' }).first().click();

		await expect(audio(page)).toHaveAttribute('src', '/api/tracks/track-1/play#t=124');
		await expect.poll(() => audioTime(page)).toBeGreaterThanOrEqual(124);
	});

	test('a marker seeks the loaded Track', async ({ page }) => {
		await open(page, 'track-1');
		await page.getByRole('button', { name: 'Play Knees Up' }).click();
		await metadataLoaded(page);

		await page.getByTestId('marker').nth(1).click();

		await expect.poll(() => audioTime(page)).toBeGreaterThanOrEqual(124);
		expect(await audioTime(page)).toBeLessThan(135);
	});

	test('seek by clicking the waveform of the loaded Track', async ({ page }) => {
		await open(page, 'track-1');
		await page.getByRole('button', { name: 'Play Knees Up' }).click();
		await metadataLoaded(page);
		const slider = pageWaveform(page);
		const box = await slider.boundingBox();

		await slider.click({ position: { x: box.width * 0.75, y: box.height / 2 } });

		await expect.poll(() => audioTime(page)).toBeGreaterThanOrEqual(150);
		expect(await audioTime(page)).toBeLessThan(165);
		await expect(slider).toHaveAttribute('aria-valuenow', /^1[5-9]\d$/);
		await expect(page.getByTestId('track-waveform').getByTestId('played-clip')).toHaveAttribute(
			'width',
			/^1[5-6]\d/
		);
	});

	test('start another Track from its waveform', async ({ page }) => {
		await open(page, 'track-1');
		await page.getByRole('button', { name: 'Play Knees Up' }).click();
		await metadataLoaded(page);
		await navigate(page, '/tracks/track-2');
		await expect(page.getByRole('heading', { level: 1, name: 'Reel' })).toBeVisible();
		const slider = pageWaveform(page);
		const box = await slider.boundingBox();

		await slider.click({ position: { x: box.width / 2, y: box.height / 2 } });

		await expect(audio(page)).toHaveAttribute('src', '/api/tracks/track-2/play');
		await expect.poll(() => audioTime(page)).toBeGreaterThanOrEqual(100);
	});

	test('the page waveform can be used with the keyboard', async ({ page }) => {
		await open(page, 'track-1');
		await page.getByRole('button', { name: 'Play Knees Up' }).click();
		await metadataLoaded(page);
		await audio(page).evaluate((a) => {
			a.pause();
			a.currentTime = 84;
		});

		await pageWaveform(page).focus();
		await page.keyboard.press('PageDown');

		await expect.poll(() => audioTime(page)).toBeGreaterThanOrEqual(124);
	});

	test('Up next lists the player’s queue', async ({ page }) => {
		await open(page, 'track-1');
		await page.goto('/tracks');
		await page.getByRole('button', { name: 'play track Knees Up button' }).click();
		await playerBar(page).getByRole('link', { name: 'Knees Up' }).click();

		const next = page.getByTestId('up-next');
		await expect(page.getByRole('heading', { level: 2, name: 'Up next' })).toBeVisible();
		await expect(next.getByRole('button', { name: 'Play Reel' })).toBeVisible();
		await expect(next.getByRole('button', { name: 'Play Knees Up' })).toBeVisible();
	});
});
