import { expect, test } from '@playwright/test';

// UI-only tests for the track spec's "Add a selection to an Album", "Set the Artist of a selection" and the
// playlist spec's "Add a selection of Tracks to a playlist": the REST API is mocked with page.route.
const ALICE = { id: 'account-alice', displayName: 'Alice Liddell', admin: false };
const BOB = { id: 'account-bob', displayName: 'Bob', admin: false };

const track = (id, title, artist, owner = ALICE, extra = {}) => ({
	id,
	title,
	description: null,
	artist,
	album: null,
	format: 'MP3',
	tags: [],
	owner: { id: owner.id, displayName: owner.displayName },
	...extra
});

const FIVE = track('t1', 'Five and Drive', 'Michael McGoldrick');
const WASSALOU = track('t2', 'Wassalou River', 'Michael McGoldrick');
const NOVA = track('t3', 'Trip to Nova Scotia', 'Michael McGoldrick');
const KESH = track('t4', 'The Kesh', 'Matt Molloy', BOB);
const LISTED = [FIVE, WASSALOU, NOVA, KESH];

const ARC = {
	id: 'album-arc',
	title: 'Arc',
	artist: 'Michael McGoldrick',
	releaseDate: '2018-03-01',
	trackCount: 11
};
const WIRED = { id: 'album-wired', title: 'Wired', artist: 'Michael McGoldrick', trackCount: 9 };

/**
 * Opens the Tracks page with the API mocked and records the calls that change something. `tracks` can be a function,
 * to change what a later search returns.
 */
async function openTracks(page, context, { account = ALICE, tracks = () => LISTED } = {}) {
	const calls = [];
	await page.route('**/api/tracks/*/waveform', (route) =>
		route.fulfill({ json: { status: 'FAILED', peaks: [] } })
	);
	await page.route('**/api/tracks/comment-counts*', (route) => route.fulfill({ json: {} }));
	await page.route('**/api/me/favourites/ids', (route) => route.fulfill({ json: [] }));
	await page.route('**/api/albums/search*', (route) => {
		const q = new URL(route.request().url()).searchParams.get('q') ?? '';
		const items = [ARC, WIRED].filter((a) => a.title.toLowerCase().includes(q.toLowerCase()));
		return route.fulfill({ json: { items, nextCursor: null } });
	});
	await page.route('**/api/artists?*', (route) =>
		route.fulfill({ json: { items: [{ id: 'a1', name: 'Dervish' }], nextCursor: null } })
	);
	await context.addCookies([
		{ name: 'XSRF-TOKEN', value: 'csrf-123', url: 'http://localhost:4173' }
	]);
	await page.route('**/api/me', (route) =>
		account ? route.fulfill({ json: account }) : route.fulfill({ status: 401 })
	);
	await page.route('**/api/tracks/search*', (route) =>
		route.fulfill({ json: { items: tracks(), nextCursor: null } })
	);
	await page.route(/\/api\/tracks\/t\d$/, (route) => route.fulfill({ status: 404 }));
	await page.route('**/api/tracks', (route) => {
		if (route.request().method() !== 'PATCH') return route.fallback();
		calls.push({ method: 'PATCH', path: '/api/tracks', body: route.request().postDataJSON() });
		return calls.respond ? calls.respond(route) : route.fulfill({ status: 204 });
	});
	await page.route('**/api/albums', (route) => {
		if (route.request().method() !== 'POST') return route.fallback();
		const body = route.request().postDataJSON();
		calls.push({ method: 'POST', path: '/api/albums', body });
		return route.fulfill({
			status: 201,
			json: { id: 'album-new', title: body.title, artist: body.artist }
		});
	});
	await page.route('**/api/albums/*/tracks', (route) => {
		const method = route.request().method();
		if (method !== 'POST') return route.fallback();
		calls.push({
			method,
			path: new URL(route.request().url()).pathname,
			body: route.request().postDataJSON(),
			csrf: route.request().headers()['x-xsrf-token']
		});
		return calls.respond ? calls.respond(route) : route.fulfill({ status: 204 });
	});
	await page.goto('/tracks');
	await expect(page.getByTestId('track-t1')).toBeVisible();
	return calls;
}

const tick = async (page, ...titles) => {
	// One after the other: each tick changes what the next click lands on
	for (const title of titles) {
		await page.getByRole('checkbox', { name: `Select ${title}` }).click();
	}
};
const bar = (page) => page.getByRole('region', { name: 'Selection' });
const toast = (page) => page.locator('[aria-live="polite"]').last();

test.describe('add a selection to an Album', () => {
	test('choosing an existing Album sends the ids in the list’s order and confirms the count', async ({
		page,
		context
	}) => {
		const calls = await openTracks(page, context);
		await tick(page, 'Trip to Nova Scotia', 'Five and Drive', 'Wassalou River');

		await bar(page).getByRole('button', { name: 'Add to album' }).click();
		const picker = page.getByRole('dialog', { name: 'Add to album' });
		await expect(picker.getByText('Add 3 tracks to an album')).toBeVisible();
		await picker.getByRole('button', { name: /Arc/ }).click();

		await expect(toast(page)).toContainText('3 tracks added to “Arc”.');
		expect([...calls]).toEqual([
			{
				method: 'POST',
				path: '/api/albums/album-arc/tracks',
				body: { trackIds: ['t1', 't2', 't3'] },
				csrf: 'csrf-123'
			}
		]);
		await expect(bar(page)).toHaveCount(0);
	});

	test('the picker searches Albums by the typed words', async ({ page, context }) => {
		await openTracks(page, context);
		await tick(page, 'Five and Drive');

		await bar(page).getByRole('button', { name: 'Add to album' }).click();
		const picker = page.getByRole('dialog', { name: 'Add to album' });
		await expect(picker.getByRole('button', { name: /Arc/ })).toBeVisible();
		await expect(picker.getByRole('button', { name: /Wired/ })).toBeVisible();
		await picker.getByRole('searchbox').fill('wir');

		await expect(picker.getByRole('button', { name: /Wired/ })).toBeVisible();
		await expect(picker.getByRole('button', { name: /Arc/ })).toHaveCount(0);
		await expect(picker.getByRole('button', { name: /Wired/ })).toContainText(
			'Michael McGoldrick · 9 tracks'
		);
	});

	test('"Create" takes the common Artist of the selection and adds the Tracks to the new Album', async ({
		page,
		context
	}) => {
		const calls = await openTracks(page, context);
		await tick(page, 'Five and Drive', 'Wassalou River', 'Trip to Nova Scotia');

		await bar(page).getByRole('button', { name: 'Add to album' }).click();
		const picker = page.getByRole('dialog', { name: 'Add to album' });
		await picker.getByRole('searchbox').fill('Arc (live)');
		const create = picker.getByRole('button', {
			name: 'Create “Arc (live)” by Michael McGoldrick'
		});
		await expect(create).toContainText('Artist taken from the selection');
		await expect(picker.getByLabel('Artist of the new album')).toHaveCount(0);
		await create.click();

		await expect(toast(page)).toContainText('3 tracks added to “Arc (live)”.');
		expect(calls.map((c) => `${c.method} ${c.path}`)).toEqual([
			'POST /api/albums',
			'POST /api/albums/album-new/tracks'
		]);
		expect(calls[0].body).toEqual({
			title: 'Arc (live)',
			artist: 'Michael McGoldrick',
			releaseDate: null
		});
		expect(calls[1].body).toEqual({ trackIds: ['t1', 't2', 't3'] });
	});

	test('asks for the Artist of a new Album when the selection has several', async ({
		page,
		context
	}) => {
		const calls = await openTracks(page, context);
		await tick(page, 'Five and Drive', 'The Kesh');

		await bar(page).getByRole('button', { name: 'Add to album' }).click();
		const picker = page.getByRole('dialog', { name: 'Add to album' });
		await picker.getByRole('searchbox').fill('Sessions');
		const create = picker.getByRole('button', { name: /^Create “Sessions”/ });
		await expect(create).toBeDisabled();
		await picker.getByLabel('Artist of the new album').fill('Various');
		await expect(create).toHaveAccessibleName(/Create “Sessions” by Various/);
		await create.click();

		await expect(toast(page)).toContainText('2 tracks added to “Sessions”.');
		expect(calls[0].body.artist).toBe('Various');
	});

	test('a Track that may not be moved refuses the whole selection and is named', async ({
		page,
		context
	}) => {
		const calls = await openTracks(page, context);
		calls.respond = (route) => route.fulfill({ status: 403 });
		await tick(page, 'Five and Drive', 'The Kesh');

		await bar(page).getByRole('button', { name: 'Add to album' }).click();
		await page
			.getByRole('dialog', { name: 'Add to album' })
			.getByRole('button', { name: /Arc/ })
			.click();

		await expect(toast(page)).toContainText('Nothing was added: you may not change “The Kesh”.');
		// the selection stays, so that it can be corrected
		await expect(bar(page)).toContainText('2 selected');
	});

	test('Escape closes the picker before it clears the selection', async ({ page, context }) => {
		await openTracks(page, context);
		await tick(page, 'Five and Drive');
		const trigger = bar(page).getByRole('button', { name: 'Add to album' });
		await trigger.click();

		await page.keyboard.press('Escape');

		await expect(page.getByRole('dialog', { name: 'Add to album' })).toHaveCount(0);
		await expect(trigger).toBeFocused();
		await expect(bar(page)).toContainText('1 selected');
		await page.keyboard.press('Escape');
		await expect(bar(page)).toHaveCount(0);
	});
});

test.describe('add a selection to a playlist', () => {
	const SESSION = {
		id: 'pl-1',
		name: 'Session tunes',
		trackCount: 1,
		updatedAt: '2026-11-27T10:00:00Z'
	};

	async function withPlaylists(page, context) {
		const puts = [];
		const created = [];
		await page.route('**/api/playlists?*', (route) =>
			route.fulfill({ json: { items: [SESSION], nextCursor: null } })
		);
		await page.route('**/api/playlists', (route) => {
			if (route.request().method() === 'GET')
				return route.fulfill({ json: { items: [SESSION], nextCursor: null } });
			created.push(route.request().postDataJSON());
			return route.fulfill({
				status: 201,
				json: { id: 'pl-new', name: 'New', trackCount: 0, updatedAt: SESSION.updatedAt }
			});
		});
		await page.route('**/api/playlists/pl-1', (route) =>
			route.fulfill({ json: { ...SESSION, tracks: [WASSALOU] } })
		);
		await page.route('**/api/playlists/pl-new', (route) =>
			route.fulfill({ json: { id: 'pl-new', name: 'New', trackCount: 0, tracks: [] } })
		);
		await page.route('**/api/playlists/*/tracks/*', (route) => {
			puts.push(new URL(route.request().url()).pathname);
			return route.fulfill({ status: 204 });
		});
		await openTracks(page, context);
		return { puts, created };
	}

	test('skips the Tracks the playlist holds and reports both counts', async ({ page, context }) => {
		const { puts } = await withPlaylists(page, context);
		await tick(page, 'Five and Drive', 'Wassalou River', 'Trip to Nova Scotia');

		await bar(page).getByRole('button', { name: 'Add to playlist' }).click();
		await page
			.getByRole('dialog', { name: 'Add to playlist' })
			.getByRole('button', { name: /Session tunes/ })
			.click();

		await expect(toast(page)).toContainText(
			'2 tracks added to Session tunes, 1 was already there.'
		);
		expect(puts).toEqual(['/api/playlists/pl-1/tracks/t1', '/api/playlists/pl-1/tracks/t3']);
	});

	test('creates a playlist from the bar and adds the Tracks in the list’s order', async ({
		page,
		context
	}) => {
		const { puts, created } = await withPlaylists(page, context);
		await tick(page, 'Trip to Nova Scotia', 'Five and Drive');

		await bar(page).getByRole('button', { name: 'Add to playlist' }).click();
		const panel = page.getByRole('dialog', { name: 'Add to playlist' });
		await panel.getByRole('button', { name: 'New playlist' }).click();
		await panel.getByLabel('Name of the new playlist').fill('New');
		await panel.getByRole('button', { name: 'Create' }).click();

		await expect(toast(page)).toContainText('2 tracks added to New.');
		expect(created).toEqual([{ name: 'New', description: null }]);
		expect(puts).toEqual(['/api/playlists/pl-new/tracks/t1', '/api/playlists/pl-new/tracks/t3']);
	});
});

test.describe('set the Artist of a selection', () => {
	test('sends the name, confirms the count and shows the new Artist on the rows', async ({
		page,
		context
	}) => {
		let renamed = false;
		const calls = await openTracks(page, context, {
			tracks: () => (renamed ? LISTED.map((t) => ({ ...t, artist: 'Dervish' })) : LISTED)
		});
		calls.respond = (route) => {
			renamed = true;
			return route.fulfill({ status: 204 });
		};
		await tick(page, 'Five and Drive', 'Wassalou River', 'Trip to Nova Scotia');

		await bar(page).getByRole('button', { name: 'Set artist' }).click();
		const panel = page.getByRole('dialog', { name: 'Set artist' });
		await panel.getByLabel('Artist of 3 tracks').fill('Dervish');
		await panel.getByRole('button', { name: 'Apply' }).click();

		await expect(toast(page)).toContainText('Artist set to “Dervish” on 3 tracks.');
		expect([...calls]).toEqual([
			{
				method: 'PATCH',
				path: '/api/tracks',
				body: { trackIds: ['t1', 't2', 't3'], artist: 'Dervish' }
			}
		]);
		await expect(page.getByTestId('track-t1').getByTestId('track-artist')).toHaveText('Dervish');
		await expect(bar(page)).toHaveCount(0);
	});

	test('suggests existing Artists', async ({ page, context }) => {
		await openTracks(page, context);
		await tick(page, 'Five and Drive');

		await bar(page).getByRole('button', { name: 'Set artist' }).click();
		const field = page.getByRole('dialog', { name: 'Set artist' }).getByLabel('Artist of 1 track');
		await field.fill('Derv');

		await expect
			.poll(() => field.evaluate((input) => [...input.list.options].map((option) => option.value)))
			.toEqual(['Dervish']);
	});

	test('a refusal names the Track and keeps the selection', async ({ page, context }) => {
		const calls = await openTracks(page, context);
		calls.respond = (route) => route.fulfill({ status: 403 });
		await tick(page, 'Five and Drive', 'The Kesh');

		await bar(page).getByRole('button', { name: 'Set artist' }).click();
		const panel = page.getByRole('dialog', { name: 'Set artist' });
		await panel.getByLabel('Artist of 2 tracks').fill('Dervish');
		await panel.getByRole('button', { name: 'Apply' }).click();

		await expect(toast(page)).toContainText('Nothing was changed: you may not change “The Kesh”.');
		await expect(bar(page)).toContainText('2 selected');
	});
});

test.describe('actions on a selection', () => {
	test('an anonymous visitor has no checkbox, so no action bar and no actions', async ({
		page,
		context
	}) => {
		await openTracks(page, context, { account: null });

		await expect(page.getByRole('checkbox')).toHaveCount(0);
		for (const name of ['Add to album', 'Add to playlist', 'Set artist']) {
			await expect(page.getByRole('button', { name })).toHaveCount(0);
		}
	});

	test('the bar offers the three actions by their names', async ({ page, context }) => {
		await openTracks(page, context);
		await tick(page, 'Five and Drive');

		await expect(bar(page).getByRole('button')).toHaveText([
			'Add to album',
			'Add to playlist',
			'Set artist',
			'Clear selection'
		]);
	});
});
