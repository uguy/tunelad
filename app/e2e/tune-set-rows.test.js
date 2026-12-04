import { expect, test } from './fixtures.js';
import { emit, fakeLiveStream } from './live-stream.js';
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

async function mockApi(page, { sets = [], notes = [], counts = {} } = {}) {
	// `counts.tunes` / `counts.sets` collect the ids of each call; `answer` is the object, `status` an error
	for (const kind of ['tunes', 'sets']) {
		await page.route(`**/api/${kind}/track-counts?*`, (route) => {
			const ids = new URL(route.request().url()).searchParams.getAll('id');
			counts[kind]?.push(ids);
			if (counts.status) return route.fulfill({ status: counts.status });
			return route.fulfill({
				json: Object.fromEntries(ids.map((id) => [id, counts.answer?.[id] ?? 0]))
			});
		});
	}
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
	await expect(cooleys).toContainText('E dorian');
	await expect(page.getByRole('heading', { level: 1, name: 'Tunes' })).toBeVisible();
});

test('the List and Compact switch is the Tracks page one, and is remembered', async ({ page }) => {
	await mockApi(page);
	await page.goto('/tunes');
	await expect(page.getByTestId('tune-key')).toHaveCount(0);

	await page.getByRole('group', { name: 'View' }).getByRole('button', { name: 'Compact' }).click();
	await expect(page.getByTestId('tune-key').first()).toHaveText('E dorian');
	await expect(page.getByTestId('tune-dance').first()).toHaveText('reel');

	await page.goto('/sets');
	await expect(
		page.getByRole('group', { name: 'View' }).getByRole('button', { name: 'Compact' })
	).toHaveAttribute('aria-pressed', 'true');
});

test('one call gives the numbers of Tracks of the tunes on screen, and the rows show them', async ({
	page
}) => {
	const calls = [];
	await mockApi(page, {
		counts: { tunes: calls, answer: { 'tune-1': 12, 'tune-2': 1, 'tune-3': 0 } }
	});
	await page.goto('/tunes');

	await expect(rows(page).first()).toContainText('12 tracks');
	await expect(rows(page).nth(1)).toContainText('1 track');
	await expect(rows(page).nth(1)).not.toContainText('1 tracks');
	await expect(rows(page).nth(2)).toContainText('0 tracks');
	expect(calls).toHaveLength(1);
	expect(calls[0]).toEqual(['tune-1', 'tune-2', 'tune-3', 'tune-4']);
});

test('Compact shows the Tracks column', async ({ page }) => {
	await mockApi(page, { counts: { tunes: [], answer: { 'tune-1': 3, 'tune-2': 0 } } });
	await page.addInitScript(() => localStorage.setItem('tunelad.view', 'compact'));
	await page.goto('/tunes');

	await expect(
		page.locator('[aria-hidden="true"]').getByText('Tracks', { exact: true })
	).toBeAttached();
	await expect(page.getByTestId('tune-tracks').first()).toHaveText('3 tracks');
	await expect(page.getByTestId('tune-tracks').nth(1)).toHaveText('0 tracks');
});

test('a live refresh asks again for the counts of the tunes on screen', async ({ page }) => {
	await fakeLiveStream(page);
	const calls = [];
	const answer = { 'tune-1': 1 };
	await mockApi(page, { counts: { tunes: calls, answer } });
	await page.goto('/tunes');
	await expect(rows(page).first()).toContainText('1 track');

	answer['tune-1'] = 4;
	await emit(page, 'tune.changed', 'tune-1');

	await expect(rows(page).first()).toContainText('4 tracks');
	expect(calls).toHaveLength(2);
	expect(calls[1]).toEqual(['tune-1', 'tune-2', 'tune-3', 'tune-4']);
});

test('a failing count call leaves the tune rows intact and shows no count', async ({ page }) => {
	await mockApi(page, { counts: { tunes: [], status: 500 } });
	await page.goto('/tunes');

	await expect(rows(page)).toHaveCount(4);
	await expect(rows(page).first()).toContainText("Cooley's");
	await expect(rows(page).first()).not.toContainText('track');
	await expect(page.getByRole('alert')).toHaveCount(0);
});

test('the next page of tunes asks for the counts of its own tunes only', async ({ page }) => {
	const calls = [];
	await mockApi(page, { counts: { tunes: calls, answer: { 'tune-1': 2, 'tune-3': 5 } } });
	await page.route('**/api/tunes?*', (route) => {
		const after = new URL(route.request().url()).searchParams.get('after');
		return route.fulfill({
			json: after ? { items: [BARREL], nextCursor: null } : { items: [COOLEYS], nextCursor: 'next' }
		});
	});
	await page.goto('/tunes');
	await expect(rows(page).first()).toContainText('2 tracks');

	await page.getByTestId('tune-row').last().scrollIntoViewIfNeeded();
	await expect(rows(page).nth(1)).toContainText('5 tracks');
	expect(calls).toEqual([['tune-1'], ['tune-3']]);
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

test('one call gives the numbers of Tracks of the sets, and the rows show them', async ({
	page
}) => {
	const calls = [];
	await mockApi(page, {
		sets: [set('set-1', [COOLEYS, KESH]), set('set-2', [SLIDE])],
		counts: { sets: calls, answer: { 'set-1': 2, 'set-2': 0 } }
	});
	await page.goto('/sets');

	await expect(page.getByTestId('set-row').first()).toContainText('2 tracks');
	await expect(page.getByTestId('set-row').nth(1)).toContainText('0 tracks');
	expect(calls).toEqual([['set-1', 'set-2']]);
});

test('Compact: the Sets Tracks column, and a failing count call leaves the rows', async ({
	page
}) => {
	await mockApi(page, {
		sets: [set('set-1', [COOLEYS, KESH])],
		counts: { sets: [], answer: { 'set-1': 1 } }
	});
	await page.addInitScript(() => localStorage.setItem('tunelad.view', 'compact'));
	await page.goto('/sets');
	await expect(page.getByTestId('set-tracks')).toHaveText('1 track');

	await page.unrouteAll({ behavior: 'ignoreErrors' });
	await mockApi(page, { sets: [set('set-1', [COOLEYS, KESH])], counts: { sets: [], status: 503 } });
	await page.reload();
	await expect(page.getByTestId('set-row')).toHaveCount(1);
	await expect(page.getByTestId('set-tracks')).toHaveCount(0);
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
