import { expect, test } from '@playwright/test';

// --- Requirement: Responsive layout (appearance spec) -------------------------------------------------------

const TRACK = {
	id: 'track-1',
	title:
		'A track with a rather long title that must wrap or truncate instead of pushing the page wide',
	description: 'A reel and a song',
	artist: null,
	album: null,
	format: 'MP3',
	tags: ['reel', 'song', 'a-tag-with-a-long-name'],
	owner: { id: 'account-alice', displayName: 'Alice Liddell', admin: false }
};

test.beforeEach(async ({ page }) => {
	await page.setViewportSize({ width: 360, height: 740 });
	await page.route('**/api/me', (route) => route.fulfill({ status: 401 }));
	await page.route('**/api/login-providers', (route) =>
		route.fulfill({ json: [{ id: 'keycloak', name: 'Keycloak' }] })
	);
	await page.route('**/api/tracks/search*', (route) =>
		route.fulfill({ json: { items: [TRACK], nextCursor: null } })
	);
	await page.route('**/api/tracks/*/waveform', (route) =>
		route.fulfill({ json: { status: 'FAILED', peaks: [] } })
	);
});

for (const path of ['/', '/tracks', '/account', '/login']) {
	test(`${path} does not scroll horizontally at 360 px`, async ({ page }) => {
		await page.goto(path);
		await expect(page.getByRole('button', { name: 'Open main menu' })).toBeVisible();
		const overflow = await page.evaluate(
			() => document.documentElement.scrollWidth - document.documentElement.clientWidth
		);
		expect(overflow).toBeLessThanOrEqual(0);
	});
}

test('the navigation is in a menu button on a phone', async ({ page }) => {
	await page.goto('/tracks');
	await expect(
		page.getByRole('banner').getByRole('link', { name: 'Home', exact: true })
	).toBeHidden();
	await page.getByRole('button', { name: 'Open main menu' }).click();
	await expect(
		page.getByRole('banner').getByRole('link', { name: 'Home', exact: true })
	).toBeVisible();
});

test('the player bar does not cover the end of the page', async ({ page }) => {
	await page.goto('/tracks?play=track-1');
	await expect(page.getByRole('region', { name: 'player' })).toBeVisible();
	// the list is rendered, so that nothing grows after the scroll
	await expect(page.getByTestId('track-title').first()).toBeVisible();
	await page.evaluate(() => window.scrollTo(0, document.body.scrollHeight));
	const footer = page.getByRole('contentinfo');
	const bar = await page.getByRole('region', { name: 'player' }).boundingBox();
	const end = await footer.boundingBox();
	expect(end.y + end.height).toBeLessThanOrEqual(bar.y + 1);
});

test('a track title is readable in full on a phone', async ({ page }) => {
	// long enough to need a second line on a phone, short enough to fit two in any font
	const longTitle = 'The Humours of Lissadell and Kesh Jig';
	await page.setViewportSize({ width: 390, height: 844 });
	// the owner sees the most controls: Favourite, add to Playlist, Edit and Delete
	await page.route('**/api/me', (route) =>
		route.fulfill({ json: { ...TRACK.owner, email: 'alice@example.org' } })
	);
	await page.route('**/api/favourites*', (route) => route.fulfill({ json: [] }));
	await page.route('**/api/playlists*', (route) => route.fulfill({ json: [] }));
	await page.route('**/api/tracks/search*', (route) =>
		route.fulfill({ json: { items: [{ ...TRACK, title: longTitle }], nextCursor: null } })
	);
	await page.goto('/tracks');
	const title = page.getByTestId('track-title').first();
	await expect(title).toHaveText(longTitle);
	// wrapped over at most two lines, and not cut off by a clamp or an ellipsis
	const { lines, clipped } = await title.evaluate((element) => {
		const lineHeight = parseFloat(getComputedStyle(element).lineHeight);
		return {
			lines: Math.round(element.getBoundingClientRect().height / lineHeight),
			clipped: element.scrollHeight > element.clientHeight + 1
		};
	});
	expect(lines).toBeLessThanOrEqual(2);
	expect(clipped).toBe(false);
	// the controls sit below the title
	const favourite = await page
		.getByRole('button', { name: /^favourite track/i })
		.first()
		.boundingBox();
	const heading = await title.boundingBox();
	expect(favourite.y).toBeGreaterThanOrEqual(heading.y + heading.height - 1);
	const remove = await page.getByRole('button', { name: /^actions for track/i }).boundingBox();
	expect(remove.y).toBeGreaterThanOrEqual(heading.y + heading.height - 1);
	expect(remove.x + remove.width).toBeLessThanOrEqual(390);
	const overflow = await page.evaluate(
		() => document.documentElement.scrollWidth - document.documentElement.clientWidth
	);
	expect(overflow).toBeLessThanOrEqual(0);
});
