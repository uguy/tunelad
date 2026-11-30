import { expect, test } from '@playwright/test';

// UI-only tests for the track spec's Set and Performances (track list, edit): the REST API is mocked with page.route.
const ALICE = { id: 'account-alice', displayName: 'Alice Liddell', admin: false };
const OWNER = { id: ALICE.id, displayName: ALICE.displayName };

const performance = (position, tuneId, tuneName, danceType, startOffsetSeconds, key, notes) => ({
	position,
	tuneId,
	tuneName,
	danceType,
	startOffsetSeconds,
	key,
	notes
});
const SET = {
	id: 'set-1',
	tunes: [
		{ id: 'tune-1', name: "Cooley's", danceType: 'reel' },
		{ id: 'tune-2', name: 'The Kesh', danceType: 'jig' }
	]
};
const PERFORMANCES = [
	performance(1, 'tune-1', "Cooley's", 'reel', 0, 'Em', null),
	performance(2, 'tune-2', 'The Kesh', 'jig', 95.5, 'G', 'plays the B part twice')
];
// Search results carry neither the set nor the performances
const LISTED = {
	id: 'track-1',
	title: 'Knees Up',
	description: 'A reel and a jig',
	artist: null,
	album: null,
	format: 'MP3',
	tags: [],
	owner: OWNER
};
const WHOLE = { ...LISTED, set: SET, performances: PERFORMANCES };

async function openTracks(page, context, whole = WHOLE) {
	await page.route('**/api/tracks/*/waveform', (route) =>
		route.fulfill({ json: { status: 'FAILED', peaks: [] } })
	);
	// Comments are not under test here either
	await page.route('**/api/tracks/*/comments', (route) => route.fulfill({ json: [] }));
	await context.addCookies([
		{ name: 'XSRF-TOKEN', value: 'csrf-123', url: 'http://localhost:4173' }
	]);
	await page.route('**/api/me', (route) => route.fulfill({ json: ALICE }));
	await page.route('**/api/tracks/search*', (route) =>
		route.fulfill({ json: { items: [LISTED], nextCursor: null } })
	);
	await page.route('**/api/tracks/track-1', (route) => {
		if (route.request().method() === 'PUT') {
			return route.fulfill({
				json: { ...whole, performances: route.request().postDataJSON().performances }
			});
		}
		return route.fulfill({ json: whole });
	});
	await page.goto('/tracks');
	await expect(page.getByText('Knees Up')).toBeVisible();
}

test('performances shown with the track', async ({ page, context }) => {
	await openTracks(page, context);

	await page.getByRole('button', { name: 'show track Knees Up detail button' }).click();

	const tunes = page.getByRole('list', { name: 'tunes of Knees Up' }).getByRole('listitem');
	await expect(tunes).toHaveCount(2);
	await expect(tunes.nth(0)).toContainText("Cooley's");
	await expect(tunes.nth(0)).toContainText('key Em');
	await expect(tunes.nth(1)).toContainText('starts at 1:35.5');
	await expect(tunes.nth(1)).toContainText('key G');
	await expect(tunes.nth(1)).toContainText('plays the B part twice');
});

test('a performance plays the track from its start', async ({ page, context }) => {
	await openTracks(page, context);
	await page.route('**/api/tracks/*/play', (route) => route.fulfill({ status: 404 }));

	await page.getByRole('button', { name: 'show track Knees Up detail button' }).click();
	await page.getByRole('button', { name: 'play The Kesh from 1:35.5' }).click();

	await expect(page.locator('#player')).toHaveAttribute('src', '/api/tracks/track-1/play#t=95.5');
});

test('a track without a set shows no tunes', async ({ page, context }) => {
	await openTracks(page, context, { ...LISTED, set: null, performances: [] });

	await page.getByRole('button', { name: 'show track Knees Up detail button' }).click();

	await expect(page.getByText('A reel and a jig')).toBeVisible();
	await expect(page.getByRole('list', { name: 'tunes of Knees Up' })).toHaveCount(0);
});

test('edit the performances of a track', async ({ page, context }) => {
	await openTracks(page, context);
	const puts = [];
	page.on('request', (request) => {
		if (request.method() === 'PUT') puts.push(request.postDataJSON());
	});

	await page.getByRole('button', { name: 'actions for track Knees Up' }).click();
	await page.getByRole('menuitem', { name: 'edit track Knees Up' }).click();
	const second = page.getByRole('group', { name: /The Kesh/ });
	await expect(second.getByLabel(/Starts at/)).toHaveValue('1:35.5');
	await second.getByLabel(/Starts at/).fill('2:00');
	await second.getByLabel('Key').fill('Am');
	await page.getByRole('button', { name: 'Save' }).click();

	await expect(page.getByRole('form', { name: 'edit track Knees Up' })).toHaveCount(0);
	expect(puts).toHaveLength(1);
	expect(puts[0].performances).toEqual([
		{ key: 'Em' },
		{ startOffsetSeconds: 120, key: 'Am', notes: 'plays the B part twice' }
	]);
});

test('write a performance transcription', async ({ page, context }) => {
	await openTracks(page, context);
	const puts = [];
	page.on('request', (request) => {
		if (request.method() === 'PUT') puts.push(request.postDataJSON());
	});

	await page.getByRole('button', { name: 'actions for track Knees Up' }).click();
	await page.getByRole('menuitem', { name: 'edit track Knees Up' }).click();
	await page
		.getByRole('group', { name: /The Kesh/ })
		.getByLabel(/Transcription/)
		.fill('X:1\nK:G\nGABc|');
	await page.getByRole('button', { name: 'Save' }).click();

	await expect(page.getByRole('form', { name: 'edit track Knees Up' })).toHaveCount(0);
	expect(puts[0].performances[1].abc).toBe('X:1\nK:G\nGABc|');
	expect(puts[0].performances[0]).not.toHaveProperty('abc');
});

test('an invalid start is refused before sending', async ({ page, context }) => {
	await openTracks(page, context);
	const puts = [];
	page.on('request', (request) => request.method() === 'PUT' && puts.push(request));

	await page.getByRole('button', { name: 'actions for track Knees Up' }).click();
	await page.getByRole('menuitem', { name: 'edit track Knees Up' }).click();
	await page
		.getByRole('group', { name: /Cooley's/ })
		.getByLabel(/Starts at/)
		.fill('soon');
	await page.getByRole('button', { name: 'Save' }).click();

	await expect(page.getByRole('alert')).toContainText('The start must be a time');
	expect(puts).toHaveLength(0);
});

// --- Identification: where each performance stands, and asking again ------------------------------

const IDENTIFIED = {
	...WHOLE,
	performances: [
		{ ...PERFORMANCES[0], identification: 'nothing_found' },
		{ ...PERFORMANCES[1], identification: 'identified' }
	]
};

test('each performance says where it stands in identification', async ({ page, context }) => {
	await openTracks(page, context, IDENTIFIED);

	await page.getByRole('button', { name: 'show track Knees Up detail button' }).click();

	const tunes = page.getByRole('list', { name: 'tunes of Knees Up' }).getByRole('listitem');
	await expect(tunes.nth(0)).toContainText('Nothing found in the audio');
	await expect(tunes.nth(1)).toContainText('Identified from the audio');
});

test('the edit form shows the state next to each tune', async ({ page, context }) => {
	await openTracks(page, context, IDENTIFIED);

	await page.getByRole('button', { name: 'actions for track Knees Up' }).click();
	await page.getByRole('menuitem', { name: 'edit track Knees Up' }).click();

	await expect(page.getByRole('group', { name: /The Kesh/ })).toContainText(
		'Identified from the audio'
	);
});

test('the owner asks for identification again', async ({ page, context }) => {
	await openTracks(page, context, IDENTIFIED);
	const posts = [];
	await page.route('**/api/tracks/track-1/identification', (route) => {
		posts.push(route.request().headers()['x-xsrf-token']);
		return route.fulfill({ status: 202 });
	});

	await page.getByRole('button', { name: 'show track Knees Up detail button' }).click();
	await page.getByRole('button', { name: 'identify the tunes of Knees Up again' }).click();

	await expect(page.getByRole('status').filter({ hasText: 'Listening' })).toContainText(
		'Listening to the track'
	);
	expect(posts).toEqual(['csrf-123']);
});

test('a refused request is reported', async ({ page, context }) => {
	await openTracks(page, context, IDENTIFIED);
	await page.route('**/api/tracks/track-1/identification', (route) =>
		route.fulfill({ status: 403 })
	);

	await page.getByRole('button', { name: 'show track Knees Up detail button' }).click();
	await page.getByRole('button', { name: 'identify the tunes of Knees Up again' }).click();

	await expect(page.getByRole('alert')).toContainText('You may not change this track.');
});

test('someone else cannot ask again', async ({ page, context }) => {
	await openTracks(page, context);
	await page.route('**/api/tracks/search*', (route) =>
		route.fulfill({
			json: {
				items: [{ ...LISTED, owner: { id: 'account-bob', displayName: 'Bob Smith' } }],
				nextCursor: null
			}
		})
	);
	await page.route('**/api/tracks/track-1', (route) =>
		route.fulfill({
			json: { ...IDENTIFIED, owner: { id: 'account-bob', displayName: 'Bob Smith' } }
		})
	);
	await page.reload();

	await page.getByRole('button', { name: 'show track Knees Up detail button' }).click();

	await expect(page.getByRole('list', { name: 'tunes of Knees Up' })).toBeVisible();
	await expect(
		page.getByRole('button', { name: 'identify the tunes of Knees Up again' })
	).toHaveCount(0);
});

// --- Layout of the Performances in a card ---------------------------------------------------------

/** The boxes of the parts of a Performance row: its Tune name, start, key cell, badge and notes. */
async function partsOf(row) {
	const box = (locator) => locator.boundingBox();
	return {
		name: await box(row.getByRole('link')),
		start: await box(row.getByTestId('performance-start')),
		key: await box(row.getByText(/^key /)),
		badge: await box(row.locator('[data-identification]')),
		notes: (await row.locator('p').count()) ? await box(row.locator('p')) : null
	};
}

test('the performances line up in columns on a wide screen', async ({ page, context }) => {
	await page.setViewportSize({ width: 1024, height: 800 });
	await openTracks(page, context, IDENTIFIED);
	await page.getByRole('button', { name: 'show track Knees Up detail button' }).click();
	const rows = page.getByRole('list', { name: 'tunes of Knees Up' }).getByRole('listitem');

	const [first, second] = [await partsOf(rows.nth(0)), await partsOf(rows.nth(1))];

	expect(Math.abs(first.start.x - second.start.x)).toBeLessThan(1);
	expect(Math.abs(first.key.x - second.key.x)).toBeLessThan(1);
	expect(Math.abs(first.badge.x - second.badge.x)).toBeLessThan(1);
	// One line per row; the notes follow, starting under the Tune name
	expect(Math.abs(second.start.y - second.name.y)).toBeLessThan(second.name.height);
	expect(second.notes.y).toBeGreaterThanOrEqual(second.name.y + second.name.height - 1);
	expect(Math.abs(second.notes.x - second.name.x)).toBeLessThan(1);
});

test('a performance takes two lines on a phone, the badge on one', async ({ page, context }) => {
	await page.setViewportSize({ width: 400, height: 800 });
	const long = 'The Kesh, also known as The Castle Jig of the Rather Long Name';
	await openTracks(page, context, {
		...IDENTIFIED,
		performances: [IDENTIFIED.performances[0], { ...IDENTIFIED.performances[1], tuneName: long }]
	});
	await page.getByRole('button', { name: 'show track Knees Up detail button' }).click();
	const row = page.getByRole('list', { name: 'tunes of Knees Up' }).getByRole('listitem').nth(1);

	const parts = await partsOf(row);
	const badgeLine = await row
		.locator('[data-identification]')
		.evaluate((badge) => parseFloat(getComputedStyle(badge).lineHeight));

	expect(parts.start.y).toBeGreaterThanOrEqual(parts.name.y + parts.name.height - 1);
	// The play icon, not the button's padding, lines up with the Tune name
	const icon = await row.getByTestId('performance-start').locator('svg').boundingBox();
	expect(Math.abs(icon.x - parts.name.x)).toBeLessThan(1);
	expect(
		Math.abs(parts.badge.y + parts.badge.height / 2 - (parts.start.y + parts.start.height / 2))
	).toBeLessThan(4);
	expect(parts.badge.height).toBeLessThan(2 * badgeLine);
	expect(Math.abs(parts.notes.x - parts.name.x)).toBeLessThan(1);
	const width = await page.evaluate(() => document.documentElement.scrollWidth);
	expect(width).toBeLessThanOrEqual(400);
});
