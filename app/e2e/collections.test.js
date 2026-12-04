import { expect, test } from './fixtures.js';

// --- Requirement: Collections navigation (appearance spec) -------------------------------------------------

test.beforeEach(async ({ page }) => {
	await page.route('**/api/me', (route) => route.fulfill({ status: 401 }));
	await page.route('**/api/tracks/search*', (route) =>
		route.fulfill({ json: { items: [], nextCursor: null } })
	);
});

test('the collections navigation has Favourites and Playlists only', async ({ page }) => {
	await page.goto('/tracks');

	const nav = page.getByRole('navigation', { name: 'collections' });
	await expect(nav.getByRole('link')).toHaveText(['Favourites', 'Playlists']);
	await expect(nav.getByRole('link', { name: 'Favourites' })).toHaveAttribute(
		'href',
		'/tracks/favourites'
	);
	await expect(nav.getByRole('link', { name: 'Playlists' })).toHaveAttribute(
		'href',
		'/tracks/playlists'
	);
	await expect(nav.getByRole('link', { name: 'Albums' })).toHaveCount(0);
});

test('the collection links are chips and Log in to upload sits on the title row', async ({
	page
}) => {
	await page.goto('/tracks');

	const title = await page.getByRole('heading', { name: 'Tracks' }).boundingBox();
	const action = await page.getByRole('link', { name: 'Log in to upload' }).boundingBox();
	expect(Math.abs(title.y + title.height / 2 - (action.y + action.height / 2))).toBeLessThan(8);
	// The links are chips of the toolbar, as many as the filters
	const nav = page.getByRole('navigation', { name: 'collections' });
	await expect(nav.getByRole('link')).toHaveCount(2);
});

// /tracks/<id> is the Track page now: the old Albums path reads as the id of a Track that does not exist
test('the old albums page under tracks is gone', async ({ page }) => {
	await page.goto('/tracks/albums');

	await expect(page.getByRole('heading', { name: 'Track not found' })).toBeVisible();
});
