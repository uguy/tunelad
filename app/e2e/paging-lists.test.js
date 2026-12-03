import { expect, test } from './fixtures.js';

// UI-only tests for the paging of the albums and playlists: the REST API is mocked with page.route, 50 items a page.
const ALICE = { id: 'account-alice', displayName: 'Alice Liddell', admin: false };

/** Answers `all` 50 at a time, the cursor being the index of the first item of the next page. */
function paged(route, all) {
	const from = Number(new URL(route.request().url()).searchParams.get('after') ?? 0);
	const to = Math.min(from + 50, all.length);
	return route.fulfill({
		json: { items: all.slice(from, to), nextCursor: to < all.length ? String(to) : null }
	});
}

/**
 * Without IntersectionObserver the lists keep only their "Load more" button, so that a page is loaded when the test
 * clicks it and never because the end of the list scrolled into view (InfiniteScroll.svelte.test.ts covers that).
 */
const buttonOnly = (page) => page.addInitScript(() => delete window.IntersectionObserver);

const albums = (prefix, n) =>
	Array.from({ length: n }, (_, i) => ({
		id: `${prefix}-${i + 1}`,
		title: `${prefix} ${String(i + 1).padStart(3, '0')}`,
		artist: 'Dervish'
	}));

test('the albums load a page at a time, and a filter loads the rest', async ({ page }) => {
	await buttonOnly(page);
	await page.route('**/api/me', (route) => route.fulfill({ status: 401 }));
	const all = [...albums('Album', 120), ...albums('Altan', 3)];
	const requests = [];
	await page.route(/\/api\/albums(\?.*)?$/, (route) => {
		requests.push(new URL(route.request().url()).searchParams.get('after'));
		return paged(route, all);
	});
	await page.goto('/albums');
	await expect(page.getByTestId('album-title')).toHaveCount(50);

	await page.getByRole('button', { name: 'Load more albums' }).click();
	await expect(page.getByTestId('album-title')).toHaveCount(100);
	await page.getByLabel('Filter by title or artist').fill('altan');

	await expect(page.getByTestId('album-title')).toHaveText(['Altan 001', 'Altan 002', 'Altan 003']);
	await expect(page.getByRole('button', { name: 'Load more albums' })).toHaveCount(0);
	expect(requests).toEqual([null, '50', '100']);
});

test('the playlists load a page at a time', async ({ page }) => {
	await buttonOnly(page);
	await page.route('**/api/me', (route) => route.fulfill({ json: ALICE }));
	const all = Array.from({ length: 70 }, (_, i) => ({
		id: `p${i + 1}`,
		name: `Playlist ${String(i + 1).padStart(3, '0')}`,
		description: null,
		trackCount: 0,
		updatedAt: '2026-11-27T10:00:00Z'
	}));
	await page.route('**/api/playlists*', (route) => paged(route, all));
	await page.goto('/tracks/playlists');
	const links = page.getByRole('list', { name: 'your playlists' }).getByRole('link');
	await expect(links).toHaveCount(50);

	await page.getByRole('button', { name: 'Load more playlists' }).click();

	await expect(links).toHaveCount(70);
	await expect(page.getByRole('button', { name: 'Load more playlists' })).toHaveCount(0);
});
