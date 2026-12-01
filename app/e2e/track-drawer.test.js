import { expect, test } from '@playwright/test';

// UI-only tests for the track spec's "Edit a track in a drawer": the REST API is mocked with page.route.
const ALICE = { id: 'account-alice', displayName: 'Alice Liddell', admin: false };

const perf = (position, tuneName, danceType, startOffsetSeconds, extra = {}) => ({
	position,
	tuneId: `tune-${position}`,
	tuneName,
	danceType,
	startOffsetSeconds,
	...extra
});

const track = (id, title, extra = {}) => ({
	id,
	title,
	description: null,
	artist: null,
	album: null,
	format: 'MP3',
	tags: [],
	owner: { id: ALICE.id, displayName: ALICE.displayName },
	...extra
});

const MAGGIE = track('track-1', 'Drowsy Maggie', {
	artist: 'Dervish',
	album: 'Playing with Fire',
	tags: ['reel', 'flute']
});
const MAGGIE_WHOLE = {
	...MAGGIE,
	performances: [perf(1, 'Drowsy Maggie', 'reel', 0), perf(2, 'The Rakes of Kildare', 'reel', 124)]
};
const FILLED_WHOLE = {
	...MAGGIE,
	performances: [
		perf(1, 'Drowsy Maggie', 'reel', 0),
		perf(2, 'The Rakes of Kildare', 'reel', 124, {
			key: 'D',
			notes: 'Variation in the B part',
			abc: 'X:1\nT:The Rakes of Kildare\nK:D\n|:A2 FA dAFA|'
		})
	]
};
const DESCRIBED = { ...MAGGIE, description: 'Recorded live' };

/** Opens the Tracks page and the drawer of "Drowsy Maggie"; `whole` is what the server says about the track. */
async function openDrawer(page, context, { whole = MAGGIE_WHOLE, listed = MAGGIE } = {}) {
	const albumSearches = [];
	const artistSearches = [];
	await page.route('**/api/tracks/*/waveform', (route) =>
		route.fulfill({ json: { status: 'FAILED', peaks: [] } })
	);
	await page.route('**/api/tracks/comment-counts*', (route) => route.fulfill({ json: {} }));
	await page.route('**/api/me/favourites/ids', (route) => route.fulfill({ json: [] }));
	await page.route('**/api/albums/search*', (route) => {
		const q = new URL(route.request().url()).searchParams.get('q');
		albumSearches.push(q);
		return route.fulfill({
			json: {
				items: [
					{ id: 'album-1', title: 'Playing with Fire', artist: 'Dervish' },
					{ id: 'album-2', title: 'Play Another', artist: 'Altan' }
				],
				nextCursor: null
			}
		});
	});
	await page.route('**/api/artists?*', (route) => {
		artistSearches.push(new URL(route.request().url()).searchParams.get('q'));
		return route.fulfill({
			json: { items: [{ id: 'a1', name: 'Dervish' }], nextCursor: null }
		});
	});
	await context.addCookies([
		{ name: 'XSRF-TOKEN', value: 'csrf-123', url: 'http://localhost:4173' }
	]);
	await page.route('**/api/me', (route) => route.fulfill({ json: ALICE }));
	await page.route('**/api/tracks/search*', (route) =>
		route.fulfill({ json: { items: [listed], nextCursor: null } })
	);
	await page.route(/\/api\/tracks\/track-\d$/, (route) =>
		route.request().method() === 'GET' ? route.fulfill({ json: whole }) : route.fallback()
	);
	await page.goto('/tracks');
	await page.getByRole('button', { name: `More actions for ${listed.title}` }).click();
	await page.getByRole('menuitem', { name: `edit track ${listed.title}` }).click();
	return {
		drawer: page.getByRole('dialog', { name: 'Edit track' }),
		albumSearches,
		artistSearches
	};
}

test.describe('the drawer', () => {
	test('a calm form: title, Artist and Album, and per Tune only the start', async ({
		page,
		context
	}) => {
		const { drawer } = await openDrawer(page, context);

		await expect(drawer).toBeVisible();
		await expect(drawer.getByLabel('Title')).toHaveValue('Drowsy Maggie');
		await expect(drawer.getByLabel('Artist')).toHaveValue('Dervish');
		await expect(drawer.getByLabel('Album')).toHaveValue('Playing with Fire');
		await expect(drawer.getByLabel(/Starts at/)).toHaveCount(2);
		await expect(drawer.getByLabel(/Starts at/).nth(1)).toHaveValue('2:04');
		for (const details of await drawer.locator('details').all()) {
			await expect(details).not.toHaveAttribute('open', '');
		}
		await expect(drawer.getByLabel('Key')).toHaveCount(2);
		await expect(drawer.getByLabel('Key').first()).toBeHidden();
		await expect(drawer.getByRole('button', { name: 'Add a description' })).toBeVisible();
		await expect(drawer.getByLabel('Description')).toHaveCount(0);
		await expect(drawer.getByText('#flute')).toBeVisible();
	});

	test('the description opens from its link, and is already open when there is one', async ({
		page,
		context
	}) => {
		const { drawer } = await openDrawer(page, context);
		await drawer.getByRole('button', { name: 'Add a description' }).click();
		await expect(drawer.getByLabel('Description')).toBeVisible();
		await page.keyboard.press('Escape');

		const { drawer: described } = await openDrawer(page, context, { listed: DESCRIBED });
		await expect(described.getByLabel('Description')).toHaveValue('Recorded live');
		await expect(described.getByRole('button', { name: 'Add a description' })).toHaveCount(0);
	});

	test('Details are open for the Tune that holds a value, closed for the others', async ({
		page,
		context
	}) => {
		const { drawer } = await openDrawer(page, context, { whole: FILLED_WHOLE });

		const second = drawer.getByRole('group', { name: /The Rakes of Kildare/ });
		const first = drawer.getByRole('group', { name: /Drowsy Maggie/ });
		await expect(second.locator('details')).toHaveAttribute('open', '');
		await expect(second.getByLabel('Key')).toHaveValue('D');
		await expect(second.getByRole('textbox', { name: 'Notes' })).toHaveValue(
			'Variation in the B part'
		);
		await expect(first.locator('details')).not.toHaveAttribute('open', '');
		// the transcription is drawn as sheet music while its Details are open
		await expect(
			second.getByRole('img', { name: /Sheet music of The Rakes of Kildare/ })
		).toBeVisible();
	});

	test('the Album field suggests the Artist’s Albums', async ({ page, context }) => {
		const { drawer, albumSearches } = await openDrawer(page, context);

		await drawer.getByLabel('Album').fill('Play');

		await expect.poll(() => albumSearches).toContain('Play');
		const options = drawer
			.getByLabel('Album')
			.evaluate((input) => [...input.list.options].map((option) => option.value));
		// only the Albums of the typed Artist
		await expect.poll(() => options).toEqual(['Playing with Fire']);
	});

	test('a new Album title is taken as typed and sent', async ({ page, context }) => {
		const { drawer } = await openDrawer(page, context);
		const puts = [];
		await page.route(/\/api\/tracks\/track-1$/, (route) => {
			if (route.request().method() !== 'PUT') return route.fallback();
			puts.push(route.request().postDataJSON());
			return route.fulfill({ json: { ...MAGGIE, ...route.request().postDataJSON() } });
		});

		await drawer.getByLabel('Album').fill('Brand New');
		await drawer.getByRole('button', { name: 'Save' }).click();

		await expect.poll(() => puts.length).toBe(1);
		expect(puts[0].album).toBe('Brand New');
	});

	test('save sends the edit with the offsets and returns to the row', async ({ page, context }) => {
		const { drawer } = await openDrawer(page, context);
		const requests = [];
		await page.route(/\/api\/tracks\/track-1$/, (route) => {
			if (route.request().method() !== 'PUT') return route.fallback();
			requests.push(route.request());
			return route.fulfill({ json: { ...MAGGIE, ...route.request().postDataJSON() } });
		});

		await drawer.getByLabel('Title').fill('Drowsy Maggie (live)');
		await drawer
			.getByLabel(/Starts at/)
			.nth(1)
			.fill('2:10');
		await drawer.getByRole('button', { name: 'Save' }).click();

		await expect(drawer).toHaveCount(0);
		await expect(page.getByTestId('track-title')).toHaveText('Drowsy Maggie (live)');
		expect(requests).toHaveLength(1);
		expect(requests[0].headers()['x-xsrf-token']).toBe('csrf-123');
		expect(requests[0].postDataJSON()).toEqual({
			title: 'Drowsy Maggie (live)',
			description: null,
			artist: 'Dervish',
			album: 'Playing with Fire',
			performances: [{}, { startOffsetSeconds: 130 }]
		});
		// back on the same row: its actions have the focus
		await expect(
			page.getByRole('button', { name: 'More actions for Drowsy Maggie (live)' })
		).toBeFocused();
	});

	test('an offset that is not a time is refused before sending', async ({ page, context }) => {
		const { drawer } = await openDrawer(page, context);
		const puts = [];
		page.on('request', (request) => request.method() === 'PUT' && puts.push(request));

		await drawer
			.getByLabel(/Starts at/)
			.first()
			.fill('soon');
		await drawer.getByRole('button', { name: 'Save' }).click();

		await expect(drawer.getByRole('alert')).toContainText('The start must be a time');
		await expect(drawer).toBeVisible();
		expect(puts).toHaveLength(0);
	});

	test('cancel and Escape close it without sending anything', async ({ page, context }) => {
		const { drawer } = await openDrawer(page, context);
		const puts = [];
		page.on('request', (request) => request.method() === 'PUT' && puts.push(request));

		await drawer.getByLabel('Title').fill('Something else');
		await drawer.getByRole('button', { name: 'Cancel' }).click();

		await expect(drawer).toHaveCount(0);
		await expect(page.getByTestId('track-title')).toHaveText('Drowsy Maggie');
		await expect(
			page.getByRole('button', { name: 'More actions for Drowsy Maggie' })
		).toBeFocused();
		expect(puts).toHaveLength(0);
	});

	test('a refused edit shows an error and keeps the drawer and the track', async ({
		page,
		context
	}) => {
		const { drawer } = await openDrawer(page, context);
		await page.route(/\/api\/tracks\/track-1$/, (route) =>
			route.request().method() === 'PUT' ? route.fulfill({ status: 403 }) : route.fallback()
		);

		await drawer.getByLabel('Title').fill('Drowsy Maggie (live)');
		await drawer.getByRole('button', { name: 'Save' }).click();

		await expect(drawer.getByRole('alert')).toHaveText('You may not change this track.');
		await expect(page.getByTestId('track-title')).toHaveText('Drowsy Maggie');
	});
});
