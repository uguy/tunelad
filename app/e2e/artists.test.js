import { expect, test } from './fixtures.js';
import { emit, fakeLiveStream } from './live-stream.js';

// UI-only tests for the track spec's "Browse Artists in the UI": the REST API is mocked with page.route.
const ALICE = { id: 'account-alice', displayName: 'Alice Liddell', admin: false };

const artist = (id, name, extra = {}) => ({
	id,
	name,
	kind: 'musician',
	members: [],
	bands: [],
	instruments: ['flute'],
	origin: 'Manchester',
	trackCount: 48,
	albumCount: 7,
	tuneCount: 212,
	completeness: 0.9,
	topTunes: [],
	...extra
});
const MICHAEL = artist('michael', 'Michael McGoldrick');
const LUNASA = artist('lunasa', 'Lúnasa', {
	kind: null,
	instruments: [],
	origin: null,
	trackCount: 19,
	completeness: 0.2
});
const ALTAN = artist('altan', 'Altan', { kind: 'band', completeness: 0.6 });

async function mockApi(page, { items = [MICHAEL, ALTAN, LUNASA], paged = false } = {}) {
	const queries = [];
	await page.route('**/api/me', (route) => route.fulfill({ json: ALICE }));
	await page.route(/\/api\/artists(\?.*)?$/, (route) => {
		const url = new URL(route.request().url());
		queries.push(url.search);
		const params = url.searchParams;
		let found = items;
		if (params.get('needsInfo') === 'true') found = found.filter((a) => a.completeness < 0.5);
		if (params.get('kind') === 'band') found = found.filter((a) => a.kind === 'band');
		if (params.get('kind') === 'none') found = found.filter((a) => !a.kind);
		const q = params.get('q');
		if (q) found = found.filter((a) => a.name.toLowerCase().includes(q.toLowerCase()));
		if (paged && !params.get('after')) {
			return route.fulfill({ json: { items: found.slice(0, 2), nextCursor: 'c1' } });
		}
		return route.fulfill({
			json: { items: paged ? found.slice(2) : found, nextCursor: null }
		});
	});
	return queries;
}

const rows = (page) => page.getByTestId('artist-row');

test('the main navigation leads to the Artists page', async ({ page }) => {
	await mockApi(page);
	await page.goto('/');
	await page.getByRole('navigation').getByRole('link', { name: 'Artists' }).first().click();
	await expect(page).toHaveURL(/\/artists$/);
	await expect(page.getByRole('heading', { level: 1, name: 'Artists' })).toBeVisible();
});

test('rows show the photo or initials, kind, counts and the profile bar', async ({ page }) => {
	await mockApi(page, { items: [{ ...MICHAEL, photoUrl: '/api/artists/michael/photo' }, LUNASA] });
	await page.goto('/artists');
	await expect(rows(page)).toHaveCount(2);
	const first = rows(page).first();
	await expect(first.getByTestId('artist-name')).toHaveText('Michael McGoldrick');
	await expect(first.getByTestId('artist-subtitle')).toHaveText('flute · Manchester');
	await expect(first.getByTestId('artist-kind')).toHaveText('Musician');
	await expect(first.getByTestId('artist-tracks')).toContainText('48');
	await expect(first.getByTestId('artist-profile')).toHaveText('90%');
	await expect(first.locator('img')).toHaveAttribute('src', '/api/artists/michael/photo');
	await expect(first.getByTestId('complete-details')).toHaveCount(0);
	const second = rows(page).nth(1);
	await expect(second.getByTestId('artist-initials')).toHaveText('L');
	await expect(second.getByTestId('artist-kind')).toHaveText('Unclassified');
	await expect(second.getByTestId('artist-subtitle')).toHaveText('No details yet');
});

test('Needs info lists only Artists with little known, each with "Complete details →"', async ({
	page
}) => {
	const queries = await mockApi(page);
	await page.goto('/artists');
	await expect(rows(page)).toHaveCount(3);
	await page.getByRole('button', { name: 'Needs info' }).click();
	await expect(rows(page)).toHaveCount(1);
	await expect(rows(page).first().getByTestId('complete-details')).toHaveText('Complete details →');
	expect(queries.at(-1)).toContain('needsInfo=true');
	await rows(page).first().getByTestId('complete-details').click();
	await expect(page).toHaveURL(/\/artists\/lunasa$/);
});

test('the chips, the name and instrument words and the sort go to the server', async ({ page }) => {
	const queries = await mockApi(page);
	await page.goto('/artists');
	await expect(rows(page)).toHaveCount(3);
	await page.getByRole('button', { name: 'Bands' }).click();
	await expect(rows(page)).toHaveCount(1);
	expect(queries.at(-1)).toContain('kind=band');
	await page.getByRole('button', { name: 'Unclassified' }).click();
	await expect(rows(page)).toHaveCount(1);
	expect(queries.at(-1)).toContain('kind=none');
	await page.getByRole('button', { name: 'All' }).click();
	await page.getByLabel('Filter by name').fill('alt');
	await expect(rows(page)).toHaveCount(1);
	await expect.poll(() => queries.at(-1)).toContain('q=alt');
	await page.getByLabel('Filter by instrument').fill('flute');
	await expect.poll(() => queries.at(-1)).toContain('instrument=flute');
	await page.getByLabel('Sort by').selectOption('name');
	await expect.poll(() => queries.at(-1)).toContain('sort=name');
});

test('no match shows a message and Clear filters brings every Artist back', async ({ page }) => {
	await mockApi(page);
	await page.goto('/artists');
	await page.getByLabel('Filter by name').fill('zzz');
	await expect(page.getByRole('heading', { name: 'No results for "zzz"' })).toBeVisible();
	await page.getByRole('button', { name: 'Clear filters' }).click();
	await expect(rows(page)).toHaveCount(3);
	await expect(page.getByLabel('Filter by name')).toHaveValue('');
});

test('the list loads a page at a time', async ({ page }) => {
	const queries = await mockApi(page, { paged: true });
	await page.goto('/artists');
	// the short page does not fill the viewport, so the next one follows by itself
	await expect(rows(page)).toHaveCount(3);
	expect(queries.some((query) => query.includes('after=c1'))).toBe(true);
});

test('following an Artist name opens its page', async ({ page }) => {
	await mockApi(page);
	await page.goto('/artists');
	await rows(page).first().getByRole('link', { name: 'Michael McGoldrick' }).click();
	await expect(page).toHaveURL(/\/artists\/michael$/);
});

test('an artist.changed event refreshes the list', async ({ page }) => {
	const items = [MICHAEL];
	await fakeLiveStream(page);
	await mockApi(page, { items });
	await page.goto('/artists');
	await expect(rows(page)).toHaveCount(1);
	items.push(ALTAN);
	await emit(page, 'artist.changed', 'altan');
	await expect(rows(page)).toHaveCount(2);
});
