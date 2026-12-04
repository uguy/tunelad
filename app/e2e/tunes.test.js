import { expect, test } from './fixtures.js';

// UI-only tests: the REST API is mocked with page.route. Spec: openspec/specs/tune (UI requirements).
const ALICE = { id: 'account-alice', displayName: 'Alice Liddell', admin: false };
const COOLEYS = {
	id: 'tune-1',
	name: "Cooley's",
	aliases: ["Cooley's Reel"],
	author: null,
	danceType: 'reel',
	key: 'Edorian',
	sourceId: 27,
	abc: "X:1\nT:Cooley's\nM:4/4\nL:1/8\nK:Edor\nEBBA B2 EB|B2 AB dBAG|"
};
const KESH = {
	id: 'tune-2',
	name: 'The Kesh',
	aliases: ['Kesh Jig'],
	author: null,
	danceType: 'jig',
	key: null,
	sourceId: null,
	abc: null
};

const PERFORMANCES = [
	{
		trackId: 'track-1',
		trackTitle: 'Knees Up',
		artist: 'Altan',
		position: 1,
		startOffsetSeconds: 95.5,
		key: 'Em',
		notes: 'plays the B part twice',
		abc: "X:1\nT:Cooley's\nK:Em\nEBBA B2 EB|"
	},
	{
		trackId: 'track-2',
		trackTitle: 'Mossy Banks',
		artist: null,
		position: 2,
		startOffsetSeconds: 0,
		key: null,
		notes: null,
		abc: null
	}
];

async function mockApi(page, { loggedIn = true, performances = [] } = {}) {
	const state = { imported: [] };
	await page.route('**/api/tunes/*/performances', (route) => route.fulfill({ json: performances }));
	await page.route('**/api/me', (route) =>
		loggedIn ? route.fulfill({ json: ALICE }) : route.fulfill({ status: 401 })
	);
	await page.route('**/api/dance-types', (route) =>
		route.fulfill({ json: ['jig', 'reel', 'hornpipe'] })
	);
	await page.route('**/api/tunes?*', (route) => {
		const url = new URL(route.request().url());
		const type = url.searchParams.get('danceType');
		return route.fulfill({
			json: {
				items: [COOLEYS, KESH].filter((t) => !type || t.danceType === type),
				nextCursor: null
			}
		});
	});
	await page.route('**/api/tunes/import', (route) => {
		state.imported.push(route.request().postDataJSON().id);
		return route.fulfill({ status: 201, json: COOLEYS });
	});
	await page.route('**/api/tunes/tune-*', (route) => {
		const id = new URL(route.request().url()).pathname.split('/')[3];
		const tune = [COOLEYS, KESH].find((t) => t.id === id);
		return route.fulfill(tune ? { json: tune } : { status: 404 });
	});
	return state;
}

// --- Requirement: Tunes pages ----------------------------------------------------------------

test('tunes are listed and filtered by dance type', async ({ page }) => {
	await mockApi(page);
	await page.goto('/tunes');
	await expect(page.getByTestId('tune-name')).toHaveText(["Cooley's", 'The Kesh']);

	await page.getByLabel('Dance type').selectOption('jig');

	await expect(page.getByTestId('tune-name')).toHaveText(['The Kesh']);
});

/** `count` tunes "Tune 001"..., served 50 at a time by a cursor that is the index of the next one. */
async function mockManyTunes(page, state) {
	state.count = 120;
	state.requests = [];
	await page.route('**/api/tunes?*', (route) => {
		const url = new URL(route.request().url());
		state.requests.push(url.search);
		if (state.failAfter && url.searchParams.get('after') === state.failAfter) {
			state.failAfter = null;
			return route.fulfill({ status: 500 });
		}
		const type = url.searchParams.get('danceType');
		const total = type ? 10 : state.count;
		const from = Number(url.searchParams.get('after') ?? 0);
		const to = Math.min(from + 50, total);
		const items = Array.from({ length: to - from }, (_, i) => {
			const n = from + i + 1;
			return { ...KESH, id: `tune-${n}`, name: `Tune ${String(n).padStart(3, '0')}` };
		});
		return route.fulfill({ json: { items, nextCursor: to < total ? String(to) : null } });
	});
}

test('scrolling to the end of the list loads the next page', async ({ page }) => {
	await mockApi(page);
	const state = {};
	await mockManyTunes(page, state);
	await page.goto('/tunes');
	await expect(page.getByTestId('tune-name')).toHaveCount(50);

	await page.getByTestId('more').scrollIntoViewIfNeeded();

	await expect(page.getByTestId('tune-name')).toHaveCount(100);
	await page.getByTestId('more').scrollIntoViewIfNeeded();
	await expect(page.getByTestId('tune-name')).toHaveCount(120);
	await expect(page.getByRole('button', { name: 'Load more tunes' })).toHaveCount(0);
});

test('the Load more button loads the next page from the keyboard', async ({ page }) => {
	await mockApi(page);
	await mockManyTunes(page, {});
	await page.goto('/tunes');
	await expect(page.getByTestId('tune-name')).toHaveCount(50);

	await page.getByRole('button', { name: 'Load more tunes' }).focus();
	await page.keyboard.press('Enter');

	await expect(page.getByTestId('tune-name').nth(99)).toHaveText('Tune 100');
});

test('changing the dance type starts again from the first page', async ({ page }) => {
	await mockApi(page);
	await mockManyTunes(page, {});
	await page.goto('/tunes');
	await page.getByRole('button', { name: 'Load more tunes' }).click();
	await expect(page.getByTestId('tune-name')).toHaveCount(100);

	await page.getByLabel('Dance type').selectOption('jig');

	await expect(page.getByTestId('tune-name')).toHaveCount(10);
});

test('a failing page keeps the loaded tunes and Load more retries it', async ({ page }) => {
	await mockApi(page);
	const state = {};
	await mockManyTunes(page, state);
	state.failAfter = '50';
	await page.goto('/tunes');
	await expect(page.getByTestId('tune-name')).toHaveCount(50);

	await page.getByRole('button', { name: 'Load more tunes' }).click();
	await expect(page.getByRole('alert')).toHaveText('More tunes could not be loaded.');
	await expect(page.getByTestId('tune-name')).toHaveCount(50);

	await page.getByRole('button', { name: 'Load more tunes' }).click();

	await expect(page.getByTestId('tune-name')).toHaveCount(100);
	await expect(page.getByRole('alert')).toHaveCount(0);
});

test('import from the UI', async ({ page }) => {
	const state = await mockApi(page);
	await page.goto('/tunes/new');

	await page.getByLabel('Tune number or address').fill('https://thesession.org/tunes/27');
	await page.getByRole('button', { name: 'Import' }).click();

	await expect(page.getByRole('heading', { name: "Cooley's" })).toBeVisible();
	expect(state.imported).toEqual([27]);
});

// --- Requirement: View a Reference transcription ---------------------------------------------

test('switch to the ABC text', async ({ page }) => {
	await mockApi(page);
	await page.goto('/tunes/tune-1');

	await expect(
		page.getByRole('img', { name: /Sheet music of Cooley's/ }).locator('svg')
	).toBeVisible();
	await page.getByRole('button', { name: 'ABC text' }).click();

	await expect(page.getByText('K:Edor')).toBeVisible();
	await expect(page.locator('svg.abcjs-svg')).toHaveCount(0);
});

test('no transcription', async ({ page }) => {
	await mockApi(page);
	await page.goto('/tunes/tune-2');

	await expect(page.getByText('no transcription')).toBeVisible();
	await expect(page.getByRole('main').getByRole('button', { name: 'Play' })).toHaveCount(0);
	await expect(page.getByRole('button', { name: 'ABC text' })).toHaveCount(0);
});

// --- Requirement: Tune view shows each Performance's sheet ------------------------------------

test('a sheet for each performance with a transcription', async ({ page }) => {
	await mockApi(page, { performances: PERFORMANCES });
	await page.goto('/tunes/tune-1');

	await expect(page.getByRole('heading', { name: /Knees Up/ })).toBeVisible();
	await expect(
		page.getByRole('img', { name: /Sheet music of Cooley's as played in Knees Up/ })
	).toBeVisible();
	await expect(page.getByRole('heading', { name: /Mossy Banks/ })).toHaveCount(0);
	await expect(page.getByRole('img', { name: /Sheet music of Cooley's\. / })).toHaveCount(0);
	await expect(page.getByRole('link', { name: /Play from 1:35.5/ })).toHaveAttribute(
		'href',
		'/tracks?play=track-1&t=95.5'
	);
});

test('a performance says where it stands in identification', async ({ page }) => {
	await mockApi(page, { performances: [{ ...PERFORMANCES[0], identification: 'identified' }] });
	await page.goto('/tunes/tune-1');

	await expect(page.getByText('Identified from the audio')).toBeVisible();
});

test('the reference transcription when no performance has one', async ({ page }) => {
	await mockApi(page, { performances: [PERFORMANCES[1]] });
	await page.goto('/tunes/tune-1');

	await expect(page.getByRole('img', { name: /Sheet music of Cooley's\. / })).toBeVisible();
});

// --- Requirement: Play a Reference transcription ---------------------------------------------

test('play and stop', async ({ page }) => {
	await mockApi(page);
	await page.goto('/tunes/tune-1');

	await page.getByRole('main').getByRole('button', { name: 'Play' }).click();
	await expect(page.getByRole('button', { name: 'Stop' })).toBeVisible({ timeout: 30000 });

	await page.getByRole('button', { name: 'Stop' }).click();
	await expect(page.getByRole('main').getByRole('button', { name: 'Play' })).toBeVisible();
});
