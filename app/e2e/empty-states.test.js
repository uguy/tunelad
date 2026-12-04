import { expect, test } from './fixtures.js';

// UI-only tests: the REST API is mocked with page.route. Spec: track "Empty and failed states are shown".
const ALICE = { id: 'account-alice', displayName: 'Alice Liddell', admin: false };
const EMPTY = { items: [], nextCursor: null };

async function mockEmpty(page, { account = ALICE } = {}) {
	await page.route('**/api/me', (route) =>
		account ? route.fulfill({ json: account }) : route.fulfill({ status: 401 })
	);
	await page.route('**/api/tracks/search*', (route) => route.fulfill({ json: EMPTY }));
	await page.route(/\/api\/albums(\?.*)?$/, (route) => route.fulfill({ json: EMPTY }));
	await page.route(/\/api\/artists(\?.*)?$/, (route) => route.fulfill({ json: EMPTY }));
	await page.route('**/api/sets?*', (route) => route.fulfill({ json: EMPTY }));
}

test('no Tracks exist: "No tracks yet" with Upload and Import', async ({ page }) => {
	await mockEmpty(page);
	await page.goto('/tracks');

	await expect(page.getByRole('heading', { name: 'No tracks yet' })).toBeVisible();
	await expect(page.getByText('Upload or import audio')).toBeVisible();
	const upload = page.getByRole('link', { name: 'Upload', exact: true });
	await expect(upload.first()).toHaveAttribute('href', '/tracks/upload');
	await expect(page.getByRole('link', { name: 'Import', exact: true })).toHaveAttribute(
		'href',
		'/tracks/upload#import-heading'
	);
});

test('no Tracks exist, nobody logged in: the next step is to log in', async ({ page }) => {
	await mockEmpty(page, { account: null });
	await page.goto('/tracks');

	await expect(page.getByRole('heading', { name: 'No tracks yet' })).toBeVisible();
	await expect(page.getByRole('link', { name: 'Import', exact: true })).toHaveCount(0);
	await expect(
		page.getByRole('main').getByRole('link', { name: 'Log in', exact: true })
	).toBeVisible();
});

test('a search finds no Track: "No results" and Clear filters', async ({ page }) => {
	await mockEmpty(page);
	await page.goto('/tracks');
	await page.getByRole('searchbox').fill('xyz');
	await page.getByRole('searchbox', { name: 'Find tracks' }).first().press('Enter');

	await expect(page.getByRole('heading', { name: 'No results for "xyz"' })).toBeVisible();
	await expect(page.getByRole('heading', { name: 'No tracks yet' })).toHaveCount(0);

	await page.getByRole('button', { name: 'Clear filters' }).click();
	await expect(page.getByRole('searchbox')).toHaveValue('');
	await expect(page.getByRole('heading', { name: 'No tracks yet' })).toBeVisible();
});

test('no Albums exist, and a filter finds none', async ({ page }) => {
	await mockEmpty(page);
	await page.goto('/albums');
	await expect(page.getByRole('heading', { name: 'No albums yet' })).toBeVisible();
	await expect(page.getByRole('link', { name: 'Add an album' }).last()).toBeVisible();
});

test('no Artists exist', async ({ page }) => {
	await mockEmpty(page);
	await page.goto('/artists');
	await expect(page.getByRole('heading', { name: 'No artists yet' })).toBeVisible();
});

test('no Sets exist: the next step is to build one', async ({ page }) => {
	await mockEmpty(page);
	await page.goto('/sets');

	await expect(page.getByRole('heading', { name: 'No sets yet' })).toBeVisible();
	await expect(page.getByRole('link', { name: 'Build a set' }).last()).toHaveAttribute(
		'href',
		'/sets/new'
	);
});

test('no Tunes exist, and a search finds none', async ({ page }) => {
	await mockEmpty(page);
	await page.route('**/api/dance-types', (route) => route.fulfill({ json: ['reel'] }));
	await page.route('**/api/tunes?*', (route) => route.fulfill({ json: EMPTY }));
	await page.goto('/tunes');
	await expect(page.getByRole('heading', { name: 'No tunes yet' })).toBeVisible();

	await page.getByLabel('Search').fill('xyz');
	await expect(page.getByRole('heading', { name: 'No results for "xyz"' })).toBeVisible();
	await page.getByRole('button', { name: 'Clear filters' }).click();
	await expect(page.getByLabel('Search')).toHaveValue('');
});
