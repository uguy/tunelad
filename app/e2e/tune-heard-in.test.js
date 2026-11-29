import { expect, test } from '@playwright/test';

// UI-only tests for the tune spec's "Tune page lists the Tracks where it is heard": the REST API is mocked with
// page.route.
const KESH = {
	id: 'tune-2',
	name: 'The Kesh',
	aliases: [],
	author: null,
	danceType: 'jig',
	key: null,
	sourceId: null,
	abc: null
};

const track = (n, extra = {}) => ({
	id: `track-${n}`,
	title: `Kesh set ${String(n).padStart(3, '0')}`,
	artist: 'Dervish',
	artistId: 'artist-1',
	album: 'At the End of the Day',
	albumId: 'album-1',
	startOffsetSeconds: 0,
	catalogue: false,
	...extra
});

async function mockApi(page, answer) {
	await page.route('**/api/me', (route) => route.fulfill({ status: 401 }));
	await page.route('**/api/tunes/tune-2', (route) => route.fulfill({ json: KESH }));
	await page.route('**/api/tunes/tune-2/comments', (route) => route.fulfill({ json: [] }));
	await page.route('**/api/tunes/tune-2/performances', (route) => route.fulfill({ json: [] }));
	await page.route('**/api/tunes/tune-2/albums', (route) => route.fulfill({ json: [] }));
	await page.route('**/api/tunes/tune-2/tracks*', answer);
}

test('the tracks of the tune are listed, with a play link at the tune', async ({ page }) => {
	await mockApi(page, (route) =>
		route.fulfill({
			json: {
				items: [
					track(1, { startOffsetSeconds: 95 }),
					track(2, { catalogue: true, startOffsetSeconds: 0 })
				],
				nextCursor: null
			}
		})
	);
	await page.goto('/tunes/tune-2');

	const entries = page.getByTestId('heard-in-track');
	await expect(page.getByRole('heading', { name: 'Heard in' })).toBeVisible();
	await expect(entries).toHaveCount(2);
	await expect(entries.nth(0)).toContainText('Dervish');
	await expect(entries.nth(0)).toContainText('At the End of the Day');
	await expect(entries.nth(0)).toContainText('1:35');
	const play = entries.nth(0).getByRole('link', { name: 'Play from 1:35 in Kesh set 001' });
	await expect(play).toHaveAttribute('href', '/tracks?play=track-1&t=95');
	await expect(
		entries.nth(0).getByRole('link', { name: 'Kesh set 001', exact: true })
	).toHaveAttribute('href', '/tracks?play=track-1');

	await expect(entries.nth(1)).toContainText('No audio yet');
	await expect(entries.nth(1).getByRole('link', { name: /Play from/ })).toHaveCount(0);
});

test('there is no Heard in section when no track contains the tune', async ({ page }) => {
	await mockApi(page, (route) => route.fulfill({ json: { items: [], nextCursor: null } }));
	await page.goto('/tunes/tune-2');

	await expect(page.getByRole('heading', { name: 'The Kesh', level: 1 })).toBeVisible();
	await expect(page.getByRole('heading', { name: 'Heard in' })).toHaveCount(0);
});

test('the tracks load a page at a time', async ({ page }) => {
	const all = Array.from({ length: 70 }, (_, i) => track(i + 1));
	await mockApi(page, (route) => {
		const from = Number(new URL(route.request().url()).searchParams.get('after') ?? 0);
		const to = Math.min(from + 50, all.length);
		return route.fulfill({
			json: { items: all.slice(from, to), nextCursor: to < all.length ? String(to) : null }
		});
	});
	await page.goto('/tunes/tune-2');
	const entries = page.getByTestId('heard-in-track');
	await expect(entries).toHaveCount(50);

	await page.getByRole('button', { name: 'Load more tracks' }).click();

	await expect(entries).toHaveCount(70);
	await expect(page.getByRole('button', { name: 'Load more tracks' })).toHaveCount(0);
});
