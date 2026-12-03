import { expect, test } from './fixtures.js';

// UI-only tests for the track spec's "Edit an Artist's details in a dialog" and "A found bio is credited": the REST API
// is mocked with page.route.
const ALICE = { id: 'account-alice', displayName: 'Alice Liddell', admin: false };

const MICHAEL = {
	id: 'michael',
	name: 'Michael McGoldrick',
	kind: 'musician',
	members: [],
	bands: [
		{ id: 'flook', name: 'Flook' },
		{ id: 'lunasa', name: 'Lúnasa', from: 2003, until: 2008 }
	],
	instruments: ['flute'],
	origin: 'Manchester',
	activeSince: 1990,
	bio: 'A flute player.',
	website: 'https://mcgoldrick.example',
	photoUrl: '/api/artists/michael/photo',
	detailSources: { bio: 'declared' },
	trackCount: 0,
	albumCount: 0,
	tuneCount: 0,
	completeness: 0.8,
	topTunes: []
};
const LUNASA = {
	...MICHAEL,
	id: 'lunasa',
	name: 'Lúnasa',
	kind: 'band',
	bands: [],
	members: [{ id: 'michael', name: 'Michael McGoldrick' }],
	photoUrl: null
};
const PNG = Buffer.from(
	'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==',
	'base64'
);

/** The mocked server: `calls` lists every request that changes something, `artists` is what the server holds. */
async function mockApi(page, context, { artists = [MICHAEL, LUNASA], refuse = {} } = {}) {
	await context.addCookies([
		{ name: 'XSRF-TOKEN', value: 'csrf-123', url: 'http://localhost:4173' }
	]);
	const state = { calls: [], artists: Object.fromEntries(artists.map((a) => [a.id, a])) };
	await page.route('**/api/me', (route) => route.fulfill({ json: ALICE }));
	await page.route('**/api/artists/*/albums', (route) => route.fulfill({ json: [] }));
	await page.route(/\/api\/artists\/[^/]+\/tracks(\?.*)?$/, (route) =>
		route.fulfill({ json: { items: [], nextCursor: null } })
	);
	await page.route('**/api/artists/*/photo', (route) => {
		const method = route.request().method();
		if (method === 'GET')
			return route.fulfill({ status: 200, contentType: 'image/png', body: PNG });
		const id = route.request().url().split('/').slice(-2)[0];
		state.calls.push({
			method,
			path: '/photo',
			type: route.request().headers()['content-type'],
			size: route.request().postDataBuffer()?.length,
			csrf: route.request().headers()['x-xsrf-token']
		});
		if (refuse.photo) return route.fulfill({ status: refuse.photo });
		state.artists[id] = {
			...state.artists[id],
			photoUrl: method === 'PUT' ? `/api/artists/${id}/photo` : null
		};
		return route.fulfill({ status: 204 });
	});
	await page.route(/\/api\/artists\/[^/]+(\/(name|profile|members|bands))?$/, (route) => {
		const parts = route.request().url().split('/api/artists/')[1].split('/');
		const [id, step = ''] = parts;
		const method = route.request().method();
		if (method === 'GET') {
			const found = state.artists[id];
			return found ? route.fulfill({ json: found }) : route.fulfill({ status: 404 });
		}
		const body = route.request().postDataJSON();
		state.calls.push({ method, path: `/${step}`, body });
		if (refuse[step || 'kind']) return route.fulfill({ status: refuse[step || 'kind'] });
		const artist = state.artists[id];
		const years = (r) => ({ id: r.name.toLowerCase(), name: r.name, from: r.from, until: r.until });
		const change =
			{
				name: { name: body.name },
				'': { kind: body.kind },
				profile: body,
				members: { members: body.members?.map((m) => years(m)) },
				bands: { bands: body.bands?.map((b) => years(b)) }
			}[step] ?? {};
		state.artists[id] = { ...artist, ...change };
		return route.fulfill({ json: state.artists[id] });
	});
	return state;
}

async function openEditor(page, id = 'michael') {
	await page.goto(`/artists/${id}`);
	await page.getByRole('button', { name: 'Edit details' }).click();
	return page.getByRole('dialog', { name: 'Edit details' });
}

// Scenario: Save
test('adding the instrument "flute" and saving sends the profile and the page shows it', async ({
	page,
	context
}) => {
	const state = await mockApi(page, context, {
		artists: [{ ...MICHAEL, instruments: ['uilleann pipes'] }, LUNASA]
	});
	const dialog = await openEditor(page);

	await dialog.getByRole('textbox', { name: 'Instruments' }).fill('flute');
	await dialog.getByRole('button', { name: 'Add', exact: true }).click();
	await expect(dialog.getByRole('listitem').filter({ hasText: 'flute' })).toBeVisible();
	await expect(state.calls).toEqual([]);

	await dialog.getByRole('button', { name: 'Save' }).click();
	await expect(dialog).toBeHidden();
	// only what changed is sent: the details, not the name, the kind or the bands
	expect(state.calls).toEqual([
		{
			method: 'PUT',
			path: '/profile',
			body: {
				origin: 'Manchester',
				activeSince: 1990,
				instruments: ['uilleann pipes', 'flute'],
				bio: 'A flute player.',
				website: 'https://mcgoldrick.example'
			}
		}
	]);
	await expect(page.getByTestId('about-instruments')).toHaveText('uilleann pipes, flute');
});

test('Enter in the instrument field adds it without saving, and a token is removed one at a time', async ({
	page,
	context
}) => {
	const state = await mockApi(page, context);
	const dialog = await openEditor(page);

	await dialog.getByRole('textbox', { name: 'Instruments' }).fill('whistle');
	await page.keyboard.press('Enter');
	await expect(dialog).toBeVisible();
	await expect(page.getByTestId('artist-edit-announcer')).toHaveText('Added whistle');
	await dialog.getByRole('button', { name: 'Remove flute' }).click();
	await expect(dialog.getByRole('button', { name: 'Remove flute' })).toHaveCount(0);
	await expect(page.getByTestId('artist-edit-announcer')).toHaveText('Removed flute');
	await expect(dialog.getByRole('textbox', { name: 'Instruments' })).toBeFocused();
	expect(state.calls).toEqual([]);
});

// Scenario: Photo and years
test("a chosen photo and a Band member's years 2003 and 2008 are sent, and the page shows both", async ({
	page,
	context
}) => {
	const state = await mockApi(page, context);
	const dialog = await openEditor(page, 'lunasa');

	await dialog.getByLabel('Photo image').setInputFiles({
		name: 'band.png',
		mimeType: 'image/png',
		buffer: PNG
	});
	await expect(dialog.getByRole('img', { name: 'Photo of Lúnasa' })).toHaveAttribute(
		'src',
		/^blob:/
	);
	await dialog.getByLabel('From year of Michael McGoldrick').fill('2003');
	await dialog.getByLabel('Until year of Michael McGoldrick').fill('2008');
	await dialog.getByRole('button', { name: 'Save' }).click();
	await expect(dialog).toBeHidden();

	expect(state.calls).toEqual([
		{
			method: 'PUT',
			path: '/members',
			body: { members: [{ name: 'Michael McGoldrick', from: 2003, until: 2008 }] }
		},
		{ method: 'PUT', path: '/photo', type: 'image/png', size: PNG.length, csrf: 'csrf-123' }
	]);
	await expect(page.getByTestId('artist-members').getByText('2003 – 2008')).toBeVisible();
	await expect(page.getByRole('img', { name: 'Lúnasa photo' })).toHaveAttribute(
		'src',
		/\/api\/artists\/lunasa\/photo\?v=\d+/
	);
});

test('Remove photo is sent as DELETE and Cancel discards it', async ({ page, context }) => {
	const state = await mockApi(page, context);
	let dialog = await openEditor(page);
	await dialog.getByRole('button', { name: 'Remove photo' }).click();
	await expect(dialog.getByRole('button', { name: 'Remove photo' })).toHaveCount(0);
	await dialog.getByRole('button', { name: 'Cancel' }).click();
	await expect(dialog).toBeHidden();
	expect(state.calls).toEqual([]);

	dialog = await openEditor(page);
	await dialog.getByRole('button', { name: 'Remove photo' }).click();
	await dialog.getByRole('button', { name: 'Save' }).click();
	await expect(dialog).toBeHidden();
	expect(state.calls).toEqual([
		{ method: 'DELETE', path: '/photo', type: undefined, size: undefined, csrf: 'csrf-123' }
	]);
	await expect(page.getByTestId('artist-initials')).toHaveText('MM');
});

// Scenario: A Musician's bands
test('adding the band "Lúnasa" with years and removing "Flook" sends the bands and the page shows them', async ({
	page,
	context
}) => {
	const state = await mockApi(page, context, {
		artists: [{ ...MICHAEL, bands: [{ id: 'flook', name: 'Flook' }] }, LUNASA]
	});
	const dialog = await openEditor(page);

	await dialog.getByRole('button', { name: 'Remove Flook' }).click();
	await dialog.getByRole('button', { name: '+ Add a band' }).click();
	await expect(dialog.getByLabel('Name of band 1')).toBeFocused();
	await page.keyboard.type('Lúnasa');
	await dialog.getByLabel('From year of Lúnasa').fill('2003');
	await dialog.getByLabel('Until year of Lúnasa').fill('2008');
	await dialog.getByRole('button', { name: 'Save' }).click();
	await expect(dialog).toBeHidden();

	expect(state.calls).toEqual([
		{
			method: 'PUT',
			path: '/bands',
			body: { bands: [{ name: 'Lúnasa', from: 2003, until: 2008 }] }
		}
	]);
	const members = page.getByTestId('artist-members');
	await expect(members.getByRole('heading', { name: 'Member of' })).toBeVisible();
	await expect(members.getByRole('link', { name: 'Lúnasa' })).toBeVisible();
	await expect(members.getByText('2003 – 2008')).toBeVisible();
});

test('a 409 on the bands is shown at the bands with the dialog kept open', async ({
	page,
	context
}) => {
	await mockApi(page, context, { refuse: { bands: 409 } });
	const dialog = await openEditor(page);
	await dialog.getByRole('button', { name: 'Remove Flook' }).click();
	await dialog.getByRole('button', { name: 'Save' }).click();

	await expect(dialog).toBeVisible();
	const group = dialog.getByRole('group', { name: 'Member of bands' });
	await expect(group).toContainText('cannot be named as a band');
	await expect(group.getByLabel('Name of band 1')).toHaveAttribute('aria-invalid', 'true');
	await expect(group.getByLabel('Name of band 1')).toBeFocused();
});

// Scenario: Kind refused
test('choosing Musician for a Band with members shows the 409 at the kind and keeps the dialog open', async ({
	page,
	context
}) => {
	const state = await mockApi(page, context, { refuse: { kind: 409 } });
	const dialog = await openEditor(page, 'lunasa');

	await dialog.locator('label', { hasText: 'Musician' }).click();
	await dialog.getByRole('button', { name: 'Save' }).click();

	await expect(dialog).toBeVisible();
	const kind = dialog.getByRole('radiogroup', { name: 'Kind' });
	await expect(kind).toHaveAttribute('aria-invalid', 'true');
	await expect(kind).toContainText('A band with members cannot become a musician');
	expect(state.calls).toEqual([{ method: 'PUT', path: '/', body: { kind: 'musician' } }]);
});

test('a 409 on the name is shown at the name and a retry does not resend what succeeded', async ({
	page,
	context
}) => {
	const state = await mockApi(page, context, { refuse: { profile: 400 } });
	const dialog = await openEditor(page);

	await dialog.getByLabel('Name', { exact: true }).fill('Mick');
	await dialog.getByLabel('Website').fill('ftp://x');
	await dialog.getByRole('button', { name: 'Save' }).click();

	// the rename went through; the details are refused at the website
	await expect(dialog.getByLabel('Website')).toHaveAttribute('aria-invalid', 'true');
	await expect(dialog.getByLabel('Website')).toBeFocused();
	await expect(dialog).toContainText('http or https');
	await dialog.getByRole('button', { name: 'Save' }).click();
	await expect(dialog.getByLabel('Website')).toHaveAttribute('aria-invalid', 'true');
	expect(state.calls.map((c) => c.path)).toEqual(['/name', '/profile', '/profile']);
});

test('a name taken by another Artist is refused at the name field', async ({ page, context }) => {
	await mockApi(page, context, { refuse: { name: 409 } });
	const dialog = await openEditor(page);
	await dialog.getByLabel('Name', { exact: true }).fill('Lúnasa');
	await dialog.getByRole('button', { name: 'Save' }).click();
	const name = dialog.getByLabel('Name', { exact: true });
	await expect(name).toHaveAttribute('aria-invalid', 'true');
	await expect(dialog).toContainText('Another artist already has this name.');
});

test('an unclassified Artist is offered neither members nor bands until a kind is chosen', async ({
	page,
	context
}) => {
	await mockApi(page, context, {
		artists: [{ ...MICHAEL, kind: null, bands: [] }, LUNASA]
	});
	const dialog = await openEditor(page);
	await expect(dialog.getByTestId('membership-editor')).toHaveCount(0);
	await dialog.locator('label', { hasText: 'Band' }).click();
	await expect(dialog.getByRole('group', { name: 'Members' })).toBeVisible();
	await dialog.locator('label', { hasText: 'Musician' }).click();
	await expect(dialog.getByRole('group', { name: 'Member of bands' })).toBeVisible();
});

// A found bio is credited
test('a generated bio is marked below it, a declared bio is not', async ({ page, context }) => {
	await mockApi(page, context, {
		artists: [{ ...MICHAEL, detailSources: { bio: 'generated' } }, LUNASA]
	});
	await page.goto('/artists/michael');
	await expect(page.getByTestId('bio-mark')).toHaveText('Generated from the details');
	const box = await page.getByTestId('bio-mark').evaluate((el) => ({
		size: parseFloat(getComputedStyle(el).fontSize),
		below:
			el.getBoundingClientRect().top >= el.previousElementSibling.getBoundingClientRect().bottom - 1
	}));
	expect(box.size).toBeGreaterThanOrEqual(12);
	expect(box.below).toBe(true);

	await mockApi(page, context);
	await page.goto('/artists/lunasa');
	await expect(page.getByTestId('about-bio')).toBeVisible();
	await expect(page.getByTestId('bio-mark')).toHaveCount(0);
});
