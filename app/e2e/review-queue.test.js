import { expect, test } from '@playwright/test';

// UI-only tests: the REST API is mocked with page.route. Spec: openspec/changes/review-queue-tracks-the-import-could-not-complete.
const track = (id, title, extra = {}) => ({
	id,
	title,
	description: `${title}, described`,
	artist: null,
	album: null,
	format: 'MP3',
	tags: [],
	owner: null,
	...extra
});
const KNEES_UP = track('track-1', 'Knees Up', { albumId: 'album-1', set: { id: 'set-1' } });
const RAIN = track('track-2', 'Rain on tin', { albumId: null, set: { id: 'set-1' } });

async function mockApi(page, queue) {
	const requests = [];
	await page.route('**/api/me', (route) => route.fulfill({ status: 401 }));
	await page.route('**/api/tracks/search*', (route) =>
		route.fulfill({ json: { items: [KNEES_UP], nextCursor: null } })
	);
	await page.route('**/api/tracks?review=true*', (route) => {
		requests.push(route.request().url());
		return route.fulfill({ json: { items: queue, nextCursor: null } });
	});
	await page.route('**/api/tracks/*/waveform', (route) =>
		route.fulfill({ json: { status: 'FAILED', peaks: [] } })
	);
	return requests;
}

test('to review lists the tracks lacking an album or a set, and leaves again', async ({ page }) => {
	const requests = await mockApi(page, [RAIN]);
	await page.goto('/tracks');
	await expect(page.getByText('Knees Up')).toBeVisible();
	const toggle = page.getByRole('button', { name: 'To review' });
	await expect(toggle).toHaveAttribute('aria-pressed', 'false');

	await toggle.focus();
	await page.keyboard.press('Enter');

	await expect(toggle).toHaveAttribute('aria-pressed', 'true');
	await expect(page.getByText('Rain on tin')).toBeVisible();
	await expect(page.getByText('No album', { exact: true })).toBeVisible();
	await expect(page.getByText('Knees Up')).toHaveCount(0);
	expect(requests).toHaveLength(1);

	await toggle.click();

	await expect(page.getByText('Knees Up')).toBeVisible();
	await expect(toggle).toHaveAttribute('aria-pressed', 'false');
});

test('to review says when nothing needs review', async ({ page }) => {
	await mockApi(page, []);
	await page.goto('/tracks');

	await page.getByRole('button', { name: 'To review' }).click();

	await expect(page.getByText('Nothing to review')).toBeVisible();
});

test('the review queue has its selection bar, and leaving it clears the selection', async ({
	page
}) => {
	await mockApi(page, [RAIN]);
	await page.route('**/api/me', (route) =>
		route.fulfill({ json: { id: 'account-alice', displayName: 'Alice Liddell', admin: false } })
	);
	await page.goto('/tracks');
	await page.getByRole('button', { name: 'To review' }).click();
	await expect(page.getByText('Rain on tin')).toBeVisible();

	await page.getByRole('checkbox', { name: 'Select Rain on tin' }).check();

	await expect(page.getByText('1 selected')).toBeVisible();
	await page.keyboard.press('Escape');
	await expect(page.getByText('1 selected')).toHaveCount(0);
	await expect(page.getByRole('button', { name: 'To review' })).toHaveAttribute(
		'aria-pressed',
		'true'
	);
});
