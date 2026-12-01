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

// UI-only tests of the player bar's waveform (media spec): the REST API is mocked with page.route, serving a real
// audio fixture of about 207 seconds. Nobody is logged in.
const KNEES_UP = track('track-1', 'Knees Up', {
	artist: 'Dervish',
	performances: [performance(1, 'Drowsy Maggie', 0), performance(2, 'The Rakes of Kildare', 120)]
});
const REEL = track('track-2', 'Reel', { performances: [performance(1, 'The Kesh', 0)] });
const WAVEFORMS = { 'track-1': { status: 'READY', peaks: PEAKS } };

const playerBar = (page) => page.getByRole('region', { name: 'player' });
const seekSlider = (page) => playerBar(page).getByRole('slider', { name: 'Seek' });

async function play(page, { tracks = [KNEES_UP, REEL], waveforms = WAVEFORMS } = {}) {
	await fakeLiveStream(page);
	await mockMedia(page, { tracks, waveforms });
	await page.goto('/tracks');
	await page.getByRole('button', { name: 'play track Knees Up button' }).click();
	await expect(playerBar(page)).toBeVisible();
	await metadataLoaded(page);
	await page.waitForFunction(() => window.__live?.opened() === 1);
}

test('the bar shows the waveform with a tick per Performance and the played part highlighted', async ({
	page
}) => {
	await play(page);

	const bar = playerBar(page);
	await expect(bar.getByTestId('waveform')).toBeVisible();
	await expect(bar.getByTestId('tick')).toHaveCount(2);
	// 28 px tall, in place of the progress line, with elapsed and duration on either side
	const drawing = await bar.getByTestId('waveform-drawing').boundingBox();
	expect(drawing.height).toBe(28);
	await expect(bar.getByTestId('elapsed')).toHaveText(/^\d+:\d\d$/);
	await expect(bar.getByTestId('duration')).toHaveText('3:27');
	await expect(bar.getByTestId('played-clip')).toHaveAttribute('width', /^[1-9]/);
});

test('seek from the bar by clicking the waveform at half its width', async ({ page }) => {
	await play(page);
	const slider = seekSlider(page);
	const box = await slider.boundingBox();

	await slider.click({ position: { x: box.width / 2, y: box.height / 2 } });

	await expect.poll(() => audioTime(page)).toBeGreaterThanOrEqual(100);
	expect(await audioTime(page)).toBeLessThan(110);
});

test('seek by dragging across the waveform', async ({ page }) => {
	await play(page);
	const box = await seekSlider(page).boundingBox();

	await page.mouse.move(box.x + box.width * 0.1, box.y + box.height / 2);
	await page.mouse.down();
	await page.mouse.move(box.x + box.width * 0.75, box.y + box.height / 2, { steps: 5 });
	await page.mouse.up();

	await expect.poll(() => audioTime(page)).toBeGreaterThanOrEqual(150);
	expect(await audioTime(page)).toBeLessThan(165);
});

test('keyboard seek: the right arrow moves five seconds', async ({ page }) => {
	await play(page);
	await audio(page).evaluate((a) => {
		a.pause();
		a.currentTime = 30;
	});
	await expect.poll(() => audioTime(page)).toBeCloseTo(30, 0);

	await seekSlider(page).focus();
	await page.keyboard.press('ArrowRight');

	await expect.poll(() => audioTime(page)).toBeCloseTo(35, 0);
});

test('PageDown jumps to the start of the next Tune, PageUp back', async ({ page }) => {
	await play(page);
	await audio(page).evaluate((a) => {
		a.pause();
		a.currentTime = 84;
	});
	await expect.poll(() => audioTime(page)).toBeCloseTo(84, 0);

	await seekSlider(page).focus();
	await page.keyboard.press('PageDown');
	await expect.poll(() => audioTime(page)).toBeCloseTo(120, 0);

	await page.keyboard.press('PageUp');
	await expect.poll(() => audioTime(page)).toBeCloseTo(0, 0);
});

test('the control says its value, with the Tune playing', async ({ page }) => {
	await play(page);
	await audio(page).evaluate((a) => {
		a.pause();
		a.currentTime = 84;
	});

	await expect(seekSlider(page)).toHaveAttribute(
		'aria-valuetext',
		'1:24 of 3:27, tune 1 Drowsy Maggie'
	);
	await expect(seekSlider(page)).toHaveAttribute('aria-valuenow', '84');
});

test('the focused waveform control has a visible focus ring', async ({ page }) => {
	await play(page);

	await seekSlider(page).focus();
	// A key press makes the focus a keyboard one, which :focus-visible needs
	await page.keyboard.press('Shift');

	const outline = await seekSlider(page).evaluate((el) => getComputedStyle(el).outlineStyle);
	expect(outline).not.toBe('none');
});

test('the bar shows a thin line while the waveform is pending, and the waveform once computed', async ({
	page
}) => {
	const waveforms = { ...WAVEFORMS, 'track-1': { status: 'PENDING', peaks: [] } };
	await play(page, { waveforms });
	await expect(playerBar(page).getByTestId('waveform-placeholder')).toBeVisible();
	await expect(seekSlider(page)).toBeVisible();

	waveforms['track-1'] = { status: 'READY', peaks: PEAKS };
	await emit(page, 'waveform.computed', 'track-1');

	await expect(playerBar(page).getByTestId('waveform')).toBeVisible();
});

test('only the loaded Track asks for its waveform', async ({ page }) => {
	const asked = [];
	page.on('request', (request) => {
		const [, , , id, what] = new URL(request.url()).pathname.split('/');
		if (what === 'waveform') asked.push(id);
	});
	await play(page);

	expect(new Set(asked)).toEqual(new Set(['track-1']));
});

test('on a phone the bar keeps the Track and play, with the waveform as a thin line', async ({
	page
}) => {
	await page.setViewportSize({ width: 390, height: 800 });
	await fakeLiveStream(page);
	await mockMedia(page, { tracks: [KNEES_UP, REEL], waveforms: WAVEFORMS });
	await page.goto('/tracks');
	await page.getByRole('button', { name: 'play track Knees Up button' }).click();

	const bar = playerBar(page);
	await expect(bar.getByTestId('player-title')).toBeVisible();
	await expect(bar.getByRole('button', { name: 'Pause', exact: true })).toBeVisible();
	await expect(bar.getByTestId('waveform')).toBeHidden();
	await expect(bar.getByTestId('phone-progress')).toBeVisible();
});

// --- Requirement: Open the Track from the player bar ----------------------------------------

test('activating the title opens the Track page and playback continues', async ({ page }) => {
	await play(page);
	const before = await audioTime(page);

	await playerBar(page).getByRole('link', { name: 'Knees Up' }).click();

	await expect(page).toHaveURL(/\/tracks\/track-1$/);
	await expect(page.getByRole('heading', { level: 1, name: 'Knees Up' })).toBeVisible();
	await expect(audio(page)).toHaveAttribute('src', '/api/tracks/track-1/play');
	await expect.poll(() => audioTime(page)).toBeGreaterThan(before + 0.5);
});

test('the title and artwork links are reachable by keyboard', async ({ page }) => {
	await play(page);

	await playerBar(page).getByRole('link', { name: 'Knees Up' }).focus();
	await page.keyboard.press('Enter');

	await expect(page).toHaveURL(/\/tracks\/track-1$/);
});

test('the artwork opens the Track page too', async ({ page }) => {
	await play(page);

	await playerBar(page).getByTestId('player-artwork').click();

	await expect(page).toHaveURL(/\/tracks\/track-1$/);
});

test('the Artist name opens the Artist page when its id is known', async ({ page }) => {
	await play(page, {
		tracks: [{ ...KNEES_UP, artistId: 'artist-1' }, REEL]
	});

	const link = playerBar(page).getByRole('link', { name: 'Dervish' });
	await expect(link).toHaveAttribute('href', '/artists/artist-1');
	await link.click();

	await expect(page).toHaveURL(/\/artists\/artist-1$/);
});

test('the Artist name is plain text when its id is not known', async ({ page }) => {
	await play(page);

	await expect(playerBar(page).getByTestId('player-artist')).toHaveText('Dervish');
	await expect(playerBar(page).getByRole('link', { name: 'Dervish' })).toHaveCount(0);
});
