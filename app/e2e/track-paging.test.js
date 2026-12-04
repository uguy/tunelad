import { expect, test } from './fixtures.js';

// UI-only tests: the REST API is mocked with page.route. Spec: openspec/specs/track, search and favourite (UI
// requirements about paging).
const ALICE = { id: 'account-alice', displayName: 'Alice Liddell', admin: false };
const track = (n) => ({
	id: `track-${n}`,
	title: `Reel ${String(n).padStart(3, '0')}`,
	description: null,
	artist: null,
	album: null,
	format: 'MP3',
	tags: [],
	owner: ALICE
});
const many = (n) => Array.from({ length: n }, (_, i) => track(i + 1));

/** Pages of `size` items of `all`, the cursor being the index of the first of the next. */
function pageOf(all, url, size) {
	const from = Number(new URL(url).searchParams.get('after') ?? 0);
	const to = Math.min(from + size, all.length);
	return { items: all.slice(from, to), nextCursor: to < all.length ? String(to) : null };
}

async function mockApi(
	page,
	{ library = many(60), favourites = [], size = 30, loggedIn = true } = {}
) {
	const server = { library, favourites, searches: [] };
	await page.route('**/api/me', (route) =>
		loggedIn ? route.fulfill({ json: ALICE }) : route.fulfill({ status: 401 })
	);
	await page.route('**/api/tracks/*/waveform', (route) =>
		route.fulfill({ json: { status: 'FAILED', peaks: [] } })
	);
	// The track whole, which each card near the viewport fetches: no Performances
	await page.route('**/api/tracks/track-*', (route) => {
		const id = new URL(route.request().url()).pathname.split('/').pop();
		const track = server.library.find((t) => t.id === id);
		return track ? route.fulfill({ json: track }) : route.fulfill({ status: 404 });
	});
	await page.route('**/api/tracks/search*', (route) => {
		const url = route.request().url();
		const q = new URL(url).searchParams.get('q') ?? '';
		server.searches.push(`${q}|${new URL(url).searchParams.get('after') ?? ''}`);
		const matching = server.library.filter((t) => t.title.toLowerCase().includes(q.toLowerCase()));
		return route.fulfill({ json: pageOf(matching, url, size) });
	});
	await page.route('**/api/me/favourites*', (route) =>
		route.fulfill({ json: pageOf(server.favourites, route.request().url(), size) })
	);
	await page.route('**/api/me/favourites/ids', (route) =>
		route.fulfill({ json: server.favourites.map((t) => t.id) })
	);
	return server;
}

test('the tracks page loads the next page with Load more', async ({ page }) => {
	await mockApi(page);
	await page.goto('/tracks');
	await expect(page.getByTestId('track-title')).toHaveCount(30);

	await page.getByRole('button', { name: 'Load more tracks' }).click();

	await expect(page.getByTestId('track-title')).toHaveCount(60);
	await expect(page.getByRole('button', { name: /Load more tracks/ })).toHaveCount(0);
	await expect(page.getByTestId('track-title').last()).toHaveText('Reel 060');
});

test('the tracks page loads the next page when scrolled to the end', async ({ page }) => {
	await mockApi(page);
	await page.goto('/tracks');
	await expect(page.getByTestId('track-title')).toHaveCount(30);

	await page.getByTestId('track-title').last().scrollIntoViewIfNeeded();
	await page.mouse.wheel(0, 5000);

	await expect(page.getByTestId('track-title')).toHaveCount(60);
});

test('a new query starts again from the first page', async ({ page }) => {
	const server = await mockApi(page);
	await page.goto('/tracks');
	await page.getByRole('button', { name: 'Load more tracks' }).click();
	await expect(page.getByTestId('track-title')).toHaveCount(60);
	server.searches.length = 0;

	await page.getByRole('searchbox').fill('Reel 00');
	await page.getByRole('searchbox', { name: 'Find tracks' }).first().press('Enter');

	await expect(page.getByTestId('track-title')).toHaveCount(9);
	expect(server.searches).toEqual(['Reel 00|']);
});

test('the favourites page pages the favourites, and hearts are right beyond the loaded page', async ({
	page
}) => {
	const library = many(60);
	// 60 favourites, the most recently marked first: the first page holds tracks 60 to 31
	const favourites = [...library].reverse();
	await mockApi(page, { library, favourites });

	await page.goto('/tracks/favourites');
	await expect(page.getByTestId('track-title')).toHaveCount(30);
	await page.getByRole('button', { name: 'Load more favourites' }).click();
	await expect(page.getByTestId('track-title')).toHaveCount(60);

	// the Tracks page lists track 1, which only the second page of favourites holds
	await page.goto('/tracks');
	await expect(page.getByRole('button', { name: 'Add Reel 001 to favourites' })).toHaveAttribute(
		'aria-pressed',
		'true'
	);
});

test('a heart is right on an unloaded favourite from the first page of the Tracks page', async ({
	page
}) => {
	const library = many(60);
	await mockApi(page, { library, favourites: [library[0]] });

	await page.goto('/tracks');

	await expect(page.getByRole('button', { name: 'Add Reel 001 to favourites' })).toHaveAttribute(
		'aria-pressed',
		'true'
	);
	await expect(page.getByRole('button', { name: 'Add Reel 002 to favourites' })).toHaveAttribute(
		'aria-pressed',
		'false'
	);
});
