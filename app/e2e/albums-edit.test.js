import { expect, test } from './fixtures.js';

// UI-only tests for the track spec's "Edit an Album in a dialog" and "Delete an Album" (Confirmation): the REST API is
// mocked with page.route.
const ALICE = { id: 'account-alice', displayName: 'Alice Liddell', admin: false };

const track = (id, title, position, extra = {}) => ({
	id,
	title,
	artist: 'Michael McGoldrick',
	album: 'Arc',
	format: 'MP3',
	catalogue: false,
	albumId: 'arc',
	albumPosition: position,
	durationSeconds: 200 + position,
	tags: [],
	owner: { id: ALICE.id, displayName: ALICE.displayName },
	performances: [],
	...extra
});
const T1 = track('t1', 'Five and Drive', 1);
const T2 = track('t2', 'Wassalou River', 2);
const T3 = track('t3', 'Trip to Nova Scotia', 3);
const T4 = track('t4', 'The Soaring Eagle', 4, {
	format: null,
	catalogue: true,
	durationSeconds: null
});
// Tracks of other albums, which the selection and the search offer
const other = (id, title) =>
	track(id, title, 1, { album: null, albumId: null, albumPosition: null });
const S1 = other('s1', 'Angel Meadow');
const S2 = other('s2', "Miss Catherine McGoldrick's Jigs");
const S3 = other('s3', 'The Kesh');
const EVERY = [S1, S2, S3];

const ARC = {
	id: 'arc',
	title: 'Arc',
	artist: 'Michael McGoldrick',
	artistId: 'artist-arc',
	coverUrl: '/api/albums/arc/cover',
	releaseDate: '2018-09-14',
	description: 'Recorded live in Dublin.',
	trackCount: 4,
	playableTrackCount: 3,
	tracks: [T1, T2, T3, T4]
};

/** The mocked server: `calls` lists every request that changes something, `album` is what the server holds. */
async function mockApi(page, context, { album = ARC, refuse = {} } = {}) {
	await context.addCookies([
		{ name: 'XSRF-TOKEN', value: 'csrf-123', url: 'http://localhost:4173' }
	]);
	const state = { calls: [], album };
	await page.route('**/api/me', (route) => route.fulfill({ json: ALICE }));
	await page.route('**/api/me/favourites/ids', (route) => route.fulfill({ json: [] }));
	await page.route('**/api/tracks/comment-counts*', (route) => route.fulfill({ json: {} }));
	await page.route('**/api/tracks/*/waveform', (route) =>
		route.fulfill({ json: { status: 'FAILED', peaks: [] } })
	);
	await page.route('**/api/tracks/search*', (route) =>
		route.fulfill({ json: { items: EVERY, nextCursor: null } })
	);
	await page.route(/\/api\/tracks\/s\d$/, (route) => {
		const found = EVERY.find((t) => route.request().url().endsWith(`/${t.id}`));
		return found ? route.fulfill({ json: found }) : route.fulfill({ status: 404 });
	});
	await page.route(/\/api\/albums(\?.*)?$/, (route) =>
		route.fulfill({ json: { items: [{ ...ARC, tracks: [] }], nextCursor: null } })
	);
	await page.route('**/api/albums/arc/cover', (route) => {
		const method = route.request().method();
		if (method === 'GET') return route.fulfill({ status: 404 });
		state.calls.push({
			method,
			path: '/cover',
			type: route.request().headers()['content-type'],
			size: route.request().postDataBuffer()?.length,
			csrf: route.request().headers()['x-xsrf-token']
		});
		return route.fulfill({ status: 204 });
	});
	await page.route('**/api/albums/arc/tracks', (route) => {
		const body = route.request().postDataJSON();
		state.calls.push({ method: route.request().method(), path: '/tracks', body });
		if (refuse.tracks) return route.fulfill({ status: refuse.tracks });
		const known = [...state.album.tracks, ...EVERY];
		state.album = {
			...state.album,
			tracks: body.trackIds.map((id) => known.find((t) => t.id === id))
		};
		return route.fulfill({ status: 204 });
	});
	await page.route(/\/api\/albums\/arc$/, (route) => {
		const method = route.request().method();
		if (method === 'GET') return route.fulfill({ json: state.album });
		const body = method === 'DELETE' ? undefined : route.request().postDataJSON();
		state.calls.push({ method, path: '', body });
		if (refuse.update) return route.fulfill({ status: refuse.update });
		if (method === 'DELETE') return route.fulfill({ status: 204 });
		state.album = { ...state.album, ...body };
		return route.fulfill({ json: state.album });
	});
	return state;
}

async function openEditor(page, button = 'Edit album') {
	await page.goto('/albums/arc');
	await page.getByRole('button', { name: button }).click();
	return page.getByRole('dialog', { name: 'Edit album' });
}

const rowTitles = (dialog) =>
	dialog.getByTestId('album-edit-row').locator('span.truncate.font-medium');
const live = (page) => page.getByTestId('album-tracks-announcer');

// Scenario: Reorder and save
test('dragging a track by its handle reorders; Save sends the new order and the page lists it', async ({
	page,
	context
}) => {
	const state = await mockApi(page, context);
	const dialog = await openEditor(page, 'Add tracks');

	const rows = dialog.getByTestId('album-edit-row');
	await expect(rowTitles(dialog)).toHaveText([T1, T2, T3, T4].map((t) => t.title));
	await rows.nth(2).getByTestId('drag-handle').dragTo(rows.nth(0));
	await expect(rowTitles(dialog)).toHaveText([T3, T1, T2, T4].map((t) => t.title));
	await expect(state.calls).toEqual([]);

	await dialog.getByRole('button', { name: 'Save' }).click();
	await expect(dialog).toBeHidden();
	expect(state.calls).toEqual([
		{ method: 'PUT', path: '/tracks', body: { trackIds: ['t3', 't1', 't2', 't4'] } }
	]);
	await expect(page.getByTestId('track-title')).toHaveText([T3, T1, T2, T4].map((t) => t.title));
});

// Scenario: Keyboard
test('"Move up" moves the track, keeps the focus on it and announces the move', async ({
	page,
	context
}) => {
	const state = await mockApi(page, context);
	const dialog = await openEditor(page, 'Add tracks');

	const up = dialog.getByRole('button', { name: 'Move Trip to Nova Scotia up' });
	await up.focus();
	await page.keyboard.press('Enter');

	await expect(rowTitles(dialog)).toHaveText([T1, T3, T2, T4].map((t) => t.title));
	await expect(live(page)).toHaveText('Moved Trip to Nova Scotia to position 2 of 4');
	await expect(up).toBeFocused();

	await page.keyboard.press('Enter');
	await expect(live(page)).toHaveText('Moved Trip to Nova Scotia to position 1 of 4');
	// at the top its up button is disabled: the focus goes to the down button
	await expect(dialog.getByRole('button', { name: 'Move Trip to Nova Scotia down' })).toBeFocused();

	await dialog.getByRole('button', { name: 'Move Five and Drive down' }).click();
	await expect(live(page)).toHaveText('Moved Five and Drive to position 3 of 4');
	await expect(state.calls).toEqual([]);
});

// Scenario: Add from the selection
test('the Tracks selected on the Tracks page are offered with an "Add" each, and saved with the order', async ({
	page,
	context
}) => {
	const state = await mockApi(page, context);
	await page.goto('/tracks');
	for (const t of [S1, S2, S3]) {
		await page.getByRole('checkbox', { name: `Select ${t.title}` }).click();
	}
	// The selection outlives the Tracks page, as long as the app is not reloaded
	await page.getByRole('link', { name: 'Albums', exact: true }).first().click();
	await page.getByRole('link', { name: /Arc/ }).first().click();
	await expect(page).toHaveURL('/albums/arc');
	// the dialog below reads the selection kept by the app
	await expect(page.getByRole('button', { name: 'Add tracks' })).toBeVisible();
	await page.getByRole('button', { name: 'Add tracks' }).click();
	const dialog = page.getByRole('dialog', { name: 'Edit album' });

	await expect(dialog.getByRole('heading', { name: 'Your selection (3)' })).toBeVisible();
	await dialog.getByRole('button', { name: 'Add Angel Meadow' }).click();
	await expect(live(page)).toHaveText('Added Angel Meadow at position 5 of 5');
	await expect(dialog.getByRole('heading', { name: 'Your selection (2)' })).toBeVisible();
	await expect(rowTitles(dialog).last()).toHaveText('Angel Meadow');

	await dialog.getByRole('button', { name: 'Save' }).click();
	await expect(dialog).toBeHidden();
	expect(state.calls).toEqual([
		{ method: 'PUT', path: '/tracks', body: { trackIds: ['t1', 't2', 't3', 't4', 's1'] } }
	]);
});

test('a search of all tracks offers the ones not on the album, and Remove drops a row', async ({
	page,
	context
}) => {
	const state = await mockApi(page, context);
	const dialog = await openEditor(page, 'Add tracks');

	await dialog.getByRole('searchbox', { name: 'Search all tracks to add' }).fill('kesh');
	await dialog.getByRole('button', { name: 'Add The Kesh' }).click();
	await dialog.getByRole('button', { name: 'Remove The Soaring Eagle' }).click();
	await expect(rowTitles(dialog)).toHaveText([T1, T2, T3, S3].map((t) => t.title));
	await dialog.getByRole('button', { name: 'Save' }).click();
	await expect(dialog).toBeHidden();
	expect(state.calls).toEqual([
		{ method: 'PUT', path: '/tracks', body: { trackIds: ['t1', 't2', 't3', 's3'] } }
	]);
});

// Scenario: Change the cover
test('"Change cover" shows the image at once and sends it as the body on Save; the page then shows it', async ({
	page,
	context
}) => {
	const state = await mockApi(page, context);
	const dialog = await openEditor(page);

	const png = Buffer.from(
		'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==',
		'base64'
	);
	await dialog.getByLabel('Cover image').setInputFiles({
		name: 'cover.png',
		mimeType: 'image/png',
		buffer: png
	});
	await expect(dialog.getByRole('img', { name: 'Cover of Arc' })).toHaveAttribute('src', /^blob:/);
	await expect(state.calls).toEqual([]);

	await dialog.getByRole('button', { name: 'Save' }).click();
	await expect(dialog).toBeHidden();
	expect(state.calls).toEqual([
		{ method: 'PUT', path: '/cover', type: 'image/png', size: png.length, csrf: 'csrf-123' }
	]);
	// the URL did not change: a query parameter keeps the browser from showing the old image
	await expect(page.getByTestId('album-header').getByRole('img')).toHaveAttribute(
		'src',
		/^\/api\/albums\/arc\/cover\?v=\d+$/
	);
});

test('"Remove cover" is applied on Save, not before', async ({ page, context }) => {
	const state = await mockApi(page, context);
	const dialog = await openEditor(page);

	await dialog.getByRole('button', { name: 'Remove cover' }).click();
	await expect(dialog.getByRole('img')).toHaveCount(0);
	await expect(dialog.getByRole('button', { name: 'Remove cover' })).toHaveCount(0);
	await expect(state.calls).toEqual([]);
	await dialog.getByRole('button', { name: 'Save' }).click();
	await expect(dialog).toBeHidden();
	expect(state.calls.map(({ method, path }) => ({ method, path }))).toEqual([
		{ method: 'DELETE', path: '/cover' }
	]);
});

test('the details are saved with PUT, an empty description clearing it', async ({
	page,
	context
}) => {
	const state = await mockApi(page, context);
	const dialog = await openEditor(page);

	await dialog.getByLabel('Title').fill('Arc (2018)');
	await dialog.getByLabel('Description (optional)').fill('');
	await dialog.getByRole('button', { name: 'Save' }).click();
	await expect(dialog).toBeHidden();
	expect(state.calls).toEqual([
		{
			method: 'PUT',
			path: '',
			body: {
				title: 'Arc (2018)',
				artist: 'Michael McGoldrick',
				releaseDate: '2018-09-14',
				description: null
			}
		}
	]);
	await expect(page.getByRole('heading', { level: 1 })).toHaveText('Arc (2018)');
});

test('a title another album of the artist has is refused at its field, and the dialog stays', async ({
	page,
	context
}) => {
	await mockApi(page, context, { refuse: { update: 409 } });
	const dialog = await openEditor(page);

	await dialog.getByLabel('Title').fill('Wired');
	await dialog.getByRole('button', { name: 'Save' }).click();

	await expect(dialog.getByLabel('Title')).toHaveAttribute('aria-invalid', 'true');
	await expect(dialog.getByText('Another album of that artist has that title.')).toBeVisible();
	await expect(dialog).toBeVisible();

	await dialog.getByLabel('Title').fill('');
	await dialog.getByRole('button', { name: 'Save' }).click();
	await expect(dialog.getByText('The album needs a title.')).toBeVisible();
});

// Scenario: Cancel
test('Cancel after changing everything sends no request', async ({ page, context }) => {
	const state = await mockApi(page, context);
	const dialog = await openEditor(page);

	await dialog.getByLabel('Title').fill('Something else');
	await dialog.getByRole('button', { name: 'Remove cover' }).click();
	await dialog.getByRole('tab', { name: /^Tracks/ }).click();
	await dialog.getByRole('button', { name: 'Remove Five and Drive' }).click();
	await dialog.getByRole('button', { name: 'Move Wassalou River down' }).click();
	await dialog.getByRole('button', { name: 'Cancel' }).click();

	await expect(dialog).toBeHidden();
	await expect(page.getByRole('button', { name: 'Edit album' })).toBeFocused();
	expect(state.calls).toEqual([]);

	// reopened, the dialog starts again from the album
	await page.getByRole('button', { name: 'Edit album' }).click();
	await expect(page.getByRole('dialog').getByLabel('Title')).toHaveValue('Arc');
});

test('Escape closes the dialog without saving', async ({ page, context }) => {
	const state = await mockApi(page, context);
	const dialog = await openEditor(page);
	await dialog.getByLabel('Title').fill('Something else');
	await page.keyboard.press('Escape');
	await expect(dialog).toBeHidden();
	expect(state.calls).toEqual([]);
});

// Scenarios: Delete, Confirmation
test('"Delete album" asks first, says what happens to the tracks, and deletes only on confirmation', async ({
	page,
	context
}) => {
	const state = await mockApi(page, context);
	const dialog = await openEditor(page);

	await dialog.getByRole('button', { name: 'Delete album…' }).click();
	const confirmation = dialog.getByRole('alertdialog');
	await expect(confirmation.getByRole('heading', { name: 'Delete Arc?' })).toBeFocused();
	await expect(confirmation).toContainText('Its 3 tracks stay in Tracks.');
	await expect(confirmation).toContainText('Its 1 Catalogue Track (no audio yet) is deleted.');
	expect(state.calls).toEqual([]);

	// keeping it goes back to the form
	await confirmation.getByRole('button', { name: 'Keep album' }).click();
	await expect(dialog.getByLabel('Title')).toHaveValue('Arc');
	expect(state.calls).toEqual([]);

	await dialog.getByRole('button', { name: 'Delete album…' }).click();
	await dialog.getByRole('button', { name: 'Delete Arc', exact: true }).click();
	await expect(page).toHaveURL('/albums');
	expect(state.calls).toEqual([{ method: 'DELETE', path: '', body: undefined }]);
});
