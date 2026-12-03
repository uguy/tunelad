import { expect, test } from './fixtures.js';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

// UI-only tests: the REST API is mocked with page.route. Specs: tune "Tunes are listed as rows", set "Sets are listed
// as rows". The ABC is played by the real synth: each tune uses one pitch, and the soundfont request of that pitch
// tells which tune was heard, in which order.
const WAV = readFileSync(
	fileURLToPath(new URL('../../server/src/test/resources/audio/tune.wav', import.meta.url))
);

// Cooley's plays C, The Kesh G, Tune three E: a note file is only asked for when its tune is played
const abc = (title, note) => `X:1\nT:${title}\nM:4/4\nL:1/8\nK:C\n${note}2 ${note}2|`;
const COOLEYS = {
	id: 'tune-1',
	name: "Cooley's",
	aliases: [],
	danceType: 'reel',
	key: 'Edorian',
	abc: abc("Cooley's", 'C')
};
const KESH = {
	id: 'tune-2',
	name: 'The Kesh',
	aliases: [],
	danceType: 'jig',
	key: null,
	abc: abc('The Kesh', 'G')
};
const BARREL = {
	id: 'tune-3',
	name: 'The Barrel',
	aliases: [],
	danceType: 'jig',
	key: null,
	abc: null
};
const SLIDE = {
	id: 'tune-4',
	name: 'The Slide',
	aliases: [],
	danceType: 'slide',
	key: null,
	abc: abc('The Slide', 'E')
};
const TUNES = [COOLEYS, KESH, BARREL, SLIDE];
const set = (id, tunes) => ({
	id,
	tunes: tunes.map(({ id, name, danceType }) => ({ id, name, danceType }))
});
const TRACK = {
	id: 'track-1',
	title: 'Knees Up',
	artist: null,
	album: null,
	format: 'MP3',
	tags: [],
	owner: { id: 'account-alice', displayName: 'Alice' }
};

async function mockApi(page, { sets = [], notes = [] } = {}) {
	await page.route('**/api/me', (route) => route.fulfill({ status: 401 }));
	await page.route('**/api/dance-types', (route) => route.fulfill({ json: ['jig', 'reel'] }));
	await page.route('**/api/tunes?*', (route) =>
		route.fulfill({ json: { items: TUNES, nextCursor: null } })
	);
	await page.route('**/api/tunes/tune-*', (route) => {
		const id = new URL(route.request().url()).pathname.split('/')[3];
		return route.fulfill({ json: TUNES.find((t) => t.id === id) });
	});
	await page.route('**/api/sets?*', (route) =>
		route.fulfill({ json: { items: sets, nextCursor: null } })
	);
	await page.route('**/api/tracks/search*', (route) =>
		route.fulfill({ json: { items: [TRACK], nextCursor: null } })
	);
	await page.route('**/api/tracks/*/waveform', (route) =>
		route.fulfill({ json: { status: 'PENDING', peaks: [] } })
	);
	await page.route('**/api/tracks/*/play', (route) =>
		route.fulfill({ status: 200, headers: { 'Content-Type': 'audio/wav' }, body: WAV })
	);
	page.on('request', (request) => {
		const note = /\/soundfonts\/flute-mp3\/([A-G][b#]?\d)\.mp3/.exec(request.url());
		if (note) notes.push(note[1]);
	});
}

const rows = (page) => page.getByRole('list', { name: 'tunes' }).getByRole('listitem');

// --- Requirement: Tunes are listed as rows --------------------------------------------------

test('tunes are rows with a play button, name, Dance type and usual key', async ({ page }) => {
	await mockApi(page);
	await page.goto('/tunes');

	const cooleys = page.getByTestId('tune-row').first();
	await expect(cooleys.getByRole('link', { name: "Cooley's" })).toBeVisible();
	await expect(cooleys.getByRole('button', { name: "Play Cooley's" })).toBeEnabled();
	await expect(cooleys).toContainText('reel');
	await expect(cooleys).toContainText('Edorian');
	await expect(page.getByRole('heading', { level: 1, name: 'Tunes' })).toBeVisible();
});

test('the List and Compact switch is the Tracks page one, and is remembered', async ({ page }) => {
	await mockApi(page);
	await page.goto('/tunes');
	await expect(page.getByTestId('tune-key')).toHaveCount(0);

	await page.getByRole('group', { name: 'View' }).getByRole('button', { name: 'Compact' }).click();
	await expect(page.getByTestId('tune-key').first()).toHaveText('Edorian');
	await expect(page.getByTestId('tune-dance').first()).toHaveText('reel');

	await page.goto('/sets');
	await expect(
		page.getByRole('group', { name: 'View' }).getByRole('button', { name: 'Compact' })
	).toHaveAttribute('aria-pressed', 'true');
});

test('a tune shows the number of tracks it is heard in when the list says it', async ({ page }) => {
	await mockApi(page);
	await page.route('**/api/tunes?*', (route) =>
		route.fulfill({
			json: {
				items: [
					{ ...COOLEYS, trackCount: 12 },
					{ ...KESH, trackCount: 1 }
				],
				nextCursor: null
			}
		})
	);
	await page.goto('/tunes');

	await expect(rows(page).first()).toContainText('12 tracks');
	await expect(rows(page).nth(1)).toContainText('1 track');
});

test('play a Reference transcription', async ({ page }) => {
	const notes = [];
	await mockApi(page, { notes });
	await page.goto('/tunes');

	await page.getByRole('button', { name: "Play Cooley's" }).click();

	await expect(page.getByRole('button', { name: "Stop Cooley's" })).toBeVisible();
	await expect.poll(() => notes).toContain('C4');
	await expect(page.getByRole('status').filter({ hasText: "Playing Cooley's" })).toBeAttached();
	await page.getByRole('button', { name: "Stop Cooley's" }).click();
	await expect(page.getByRole('button', { name: "Play Cooley's" })).toBeVisible();
});

test('a tune without transcription has its play button disabled', async ({ page }) => {
	await mockApi(page);
	await page.goto('/tunes');

	await expect(
		page.getByRole('button', { name: 'Play The Barrel, no transcription yet' })
	).toBeDisabled();
});

test('playing a tune pauses the track that plays', async ({ page }) => {
	await mockApi(page);
	await page.goto('/tracks');
	await page.getByRole('button', { name: 'play track Knees Up button' }).click();
	await expect.poll(() => page.locator('#player').evaluate((a) => a.paused)).toBe(false);
	await page.getByRole('link', { name: 'Tunes', exact: true }).first().click();

	await page.getByRole('button', { name: "Play Cooley's" }).click();

	await expect(page.getByRole('button', { name: "Stop Cooley's" })).toBeVisible();
	await expect.poll(() => page.locator('#player').evaluate((a) => a.paused)).toBe(true);
});

test('playing a track stops the tune', async ({ page }) => {
	await mockApi(page);
	await page.goto('/tracks');
	await page.getByRole('button', { name: 'play track Knees Up button' }).click();
	await page.getByRole('link', { name: 'Tunes', exact: true }).first().click();
	await page.getByRole('button', { name: "Play Cooley's" }).click();
	await expect(page.getByRole('button', { name: "Stop Cooley's" })).toBeVisible();

	await page
		.getByRole('region', { name: 'player' })
		.getByRole('button', { name: 'Play', exact: true })
		.click();

	await expect(page.getByRole('button', { name: "Play Cooley's" })).toBeVisible();
	await expect.poll(() => page.locator('#player').evaluate((a) => a.paused)).toBe(false);
});

// --- Requirement: Sets are listed as rows ---------------------------------------------------

test('a set is a row with its tunes in order, their Dance types and a play button', async ({
	page
}) => {
	await mockApi(page, { sets: [set('set-1', [COOLEYS, KESH])] });
	await page.goto('/sets');

	const row = page.getByTestId('set-row').first();
	await expect(row.getByTestId('set-tunes')).toHaveText(/Cooley's\s*·\s*The Kesh/);
	await expect(
		row.getByTestId('set-tunes').getByRole('link', { name: 'The Kesh' })
	).toHaveAttribute('href', /\/tunes\/tune-2$/);
	await expect(row).toContainText('reel · jig');
	await expect(row.getByRole('button', { name: /^Play the set/ })).toBeEnabled();
});

test('play a Set', async ({ page }) => {
	const notes = [];
	await mockApi(page, { sets: [set('set-1', [COOLEYS, KESH])], notes });
	await page.goto('/sets');

	await page.getByRole('button', { name: /^Play the set/ }).click();

	await expect.poll(() => notes.filter((n) => n === 'G4').length).toBeGreaterThan(0);
	expect(notes.indexOf('C4')).toBeGreaterThanOrEqual(0);
	expect(notes.indexOf('C4')).toBeLessThan(notes.indexOf('G4'));
	await expect(page.getByRole('button', { name: /^Play the set/ })).toBeVisible();
});

test('a Tune without transcription is skipped when its Set plays', async ({ page }) => {
	const notes = [];
	await mockApi(page, { sets: [set('set-1', [COOLEYS, BARREL, SLIDE])], notes });
	await page.goto('/sets');

	await page.getByRole('button', { name: /^Play the set/ }).click();

	await expect.poll(() => notes.includes('E4')).toBe(true);
	expect(notes.indexOf('C4')).toBeLessThan(notes.indexOf('E4'));
	await expect(page.getByRole('button', { name: /^Play the set/ })).toBeVisible();
});

test('a Set whose Tunes have no transcription says so', async ({ page }) => {
	await mockApi(page, { sets: [set('set-1', [BARREL])] });
	await page.goto('/sets');

	await page.getByRole('button', { name: /^Play the set/ }).click();

	await expect(page.getByRole('alert')).toContainText('has a transcription');
});

test('Compact: one line per Set, h2 under the h1 with no skipped level', async ({ page }) => {
	await mockApi(page, { sets: [set('set-1', [COOLEYS, KESH]), set('set-2', [SLIDE])] });
	await page.addInitScript(() => localStorage.setItem('tunelad.view', 'compact'));
	await page.goto('/sets');

	await expect(page.getByTestId('set-dances')).toHaveText(['reel · jig', 'slide']);
	await expect(page.getByRole('heading', { level: 1 })).toHaveCount(1);
	await expect(page.getByRole('heading', { level: 2 })).toHaveCount(2);
	await expect(page.getByRole('heading', { level: 3 })).toHaveCount(0);
	const row = page.getByTestId('set-row').first();
	const { height } = await row.boundingBox();
	expect(height).toBeLessThan(50);
});
