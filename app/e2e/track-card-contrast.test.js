import { expect, test } from '@playwright/test';

// --- Requirement: Card elements stay distinguishable from their surface (appearance spec) ----------------------
// UI-only: the API is mocked with page.route. The fills themselves are checked by palette.test.ts; this checks that
// the Track card actually uses them, so a tag chip and a comment never take the colour of the card behind them.

const ALICE = { id: 'account-alice', displayName: 'Alice Liddell', admin: false };
const TRACK = {
	id: 'track-1',
	title: 'Knees Up',
	description: null,
	format: 'MP3',
	tags: ['reel'],
	owner: ALICE
};
const COMMENT = {
	id: 'c1',
	text: 'Lovely set',
	authorId: ALICE.id,
	authorName: ALICE.displayName,
	createdAt: '2026-01-01T10:00:00Z',
	editedAt: null
};

for (const theme of ['light', 'dark']) {
	test(`tag chips and comments stand out from the track card in the ${theme} theme`, async ({
		page
	}) => {
		await page.addInitScript((t) => localStorage.setItem('tunelad.theme', t), theme);
		await page.route('**/api/me', (route) => route.fulfill({ status: 401 }));
		await page.route('**/api/tracks/search*', (route) =>
			route.fulfill({ json: { items: [TRACK], nextCursor: null } })
		);
		await page.route('**/api/tracks/track-1', (route) => route.fulfill({ json: TRACK }));
		await page.route('**/api/tracks/*/waveform', (route) =>
			route.fulfill({ json: { status: 'FAILED', peaks: [] } })
		);
		await page.route('**/api/tracks/comment-counts*', (route) =>
			route.fulfill({ json: { 'track-1': 1 } })
		);
		await page.route('**/api/tracks/track-1/comments', (route) =>
			route.fulfill({ json: [COMMENT] })
		);

		await page.setViewportSize({ width: 1280, height: 800 });
		await page.goto('/tracks');
		await expect(page.locator('html')).toHaveAttribute('data-theme', theme);

		await page.getByRole('button', { name: /detail button/ }).click();
		// The expander is the card: the surface the chips and comments sit on
		const card = page.getByTestId('track-track-1').locator('.details');
		await card.getByRole('button', { name: /^Comments/ }).click();
		await expect(card.getByTestId('comment')).toBeVisible();

		const background = (locator) => locator.evaluate((el) => getComputedStyle(el).backgroundColor);
		const surface = await background(card);
		const canvas = await background(page.locator('body'));

		const chip = await background(card.getByRole('button', { name: '#reel' }));
		expect(chip).not.toBe(surface);
		expect(chip).not.toBe(canvas);

		// Nested by a tint, not by another hairline box
		const comment = card.getByTestId('comment');
		const fill = await background(comment);
		expect(fill).not.toBe('rgba(0, 0, 0, 0)');
		expect(fill).not.toBe(surface);
		expect(await comment.evaluate((el) => getComputedStyle(el).borderTopWidth)).toBe('0px');
	});
}
