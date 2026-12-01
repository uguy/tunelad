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
	// The track whole, which the card fetches for its Tune preview
	await page.route('**/api/tracks/track-1', (route) =>
		route.fulfill({
			json: {
				...TRACK,
				performances: [
					{ position: 1, tuneId: 'tune-1', tuneName: "Cooley's", startOffsetSeconds: 0 },
					{ position: 2, listedName: 'Mystery Jig', startOffsetSeconds: 60 }
				]
			}
		})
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
	const footer = page.getByRole('contentinfo');
	// What settles late (a waveform, an audio status) moves the end of the page: scroll again until the end is clear
	await expect
		.poll(async () => {
			await page.evaluate(() => window.scrollTo(0, document.body.scrollHeight));
			const bar = await page.getByRole('region', { name: 'player' }).boundingBox();
			const end = await footer.boundingBox();
			return end.y + end.height - (bar.y + 1);
		})
		.toBeLessThanOrEqual(0);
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

test('a track card shows the title above the owner and a one-line tune preview on a phone', async ({
	page
}) => {
	await page.goto('/tracks');
	const card = page.getByTestId('track-track-1');
	const tunes = card.getByTestId('track-tunes');
	await expect(tunes).toHaveText("Cooley's, Mystery Jig");

	const [title, owner, preview] = await Promise.all([
		card.getByTestId('track-title').boundingBox(),
		card.getByTestId('track-owner').boundingBox(),
		tunes.boundingBox()
	]);
	expect(title.y + title.height).toBeLessThanOrEqual(owner.y + 1);
	expect(owner.y).toBeLessThanOrEqual(preview.y);
	// one line: truncated, not wrapped
	const lines = await tunes.evaluate(
		(element) =>
			element.getBoundingClientRect().height / parseFloat(getComputedStyle(element).lineHeight)
	);
	expect(Math.round(lines)).toBe(1);
});

// --- Requirement: Track card layout (track spec) ------------------------------------------------------------

for (const width of [1280, 375]) {
	test(`track card uses the full width and keeps a small artwork on wide screens at ${width} px`, async ({
		page
	}) => {
		await page.setViewportSize({ width, height: 800 });
		await page.goto('/tracks');
		const card = page.getByTestId('track-track-1');
		const title = card.getByTestId('track-title');
		await expect(title).toBeVisible();

		// A small artwork beside the play button from 640 px up; none on a phone, where the title needs the room
		const artwork = card.getByTestId('track-artwork');
		if (width >= 640) {
			const box = await artwork.boundingBox();
			expect(box.width).toBeLessThanOrEqual(64);
			expect(box.height).toBeLessThanOrEqual(64);
		} else {
			await expect(artwork).toBeHidden();
		}

		const titleLeft = (await title.boundingBox()).x;
		await card.getByRole('button', { name: /detail button/ }).click();
		const details = card.locator('.details');
		await expect(details).toBeVisible();

		// The details start at the card's left padding edge, not after an artwork column
		const cardBox = await card.boundingBox();
		const detailsBox = await details.boundingBox();
		expect(detailsBox.x - cardBox.x).toBeLessThanOrEqual(24);
		expect(detailsBox.width).toBeGreaterThan(cardBox.width * 0.85);

		// No layout jump on More/Less
		expect((await title.boundingBox()).x).toBe(titleLeft);
		await card.getByRole('button', { name: /detail button/ }).click();
		await expect(details).toBeHidden();
		expect((await title.boundingBox()).x).toBe(titleLeft);
	});
}
