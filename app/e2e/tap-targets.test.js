import { expect, test } from '@playwright/test';

// --- Requirement: Responsive layout (appearance spec), touch targets ----------------------------------------

const ALICE = { id: 'account-alice', displayName: 'Alice Liddell', admin: false };
const TRACK = {
	id: 'track-1',
	title: 'Cooleys',
	description: 'A reel',
	artist: null,
	album: null,
	format: 'MP3',
	tags: ['reel', 'song'],
	owner: ALICE
};

test.beforeEach(async ({ page }) => {
	await page.route('**/api/me', (route) => route.fulfill({ json: ALICE }));
	await page.route('**/api/login-providers', (route) =>
		route.fulfill({ json: [{ id: 'keycloak', name: 'Keycloak' }] })
	);
	await page.route('**/api/tracks/search*', (route) =>
		route.fulfill({ json: { items: [TRACK], nextCursor: null } })
	);
	await page.route('**/api/tracks/*/waveform', (route) =>
		route.fulfill({ json: { status: 'FAILED', peaks: [] } })
	);
	await page.route('**/api/tracks/*/comments*', (route) =>
		route.fulfill({ json: { items: [], nextCursor: null } })
	);
	await page.route('**/api/me/favourites/ids', (route) => route.fulfill({ json: [] }));
	await page.route('**/api/me/playlists*', (route) =>
		route.fulfill({ json: { items: [], nextCursor: null } })
	);
	await page.route('**/api/tracks/track-1', (route) =>
		route.fulfill({ json: { ...TRACK, performances: [] } })
	);
});

/** The controls of the first Track card and the footer links, with their boxes. */
async function controlBoxes(page) {
	await page.goto('/tracks');
	const card = page.getByTestId('track-track-1');
	await expect(card).toBeVisible();
	// The tags and Comments are in the expander
	await card.getByRole('button', { name: /detail button/ }).click();
	const controls = [
		card.getByRole('button', { name: /to favourites/i }),
		card.getByRole('button', { name: /to a playlist/ }),
		card.getByRole('button', { name: /^More actions for/ }),
		card.getByRole('button', { name: '#reel' }),
		card.getByRole('button', { name: '#song' }),
		card.getByRole('button', { name: /^Comments/ }),
		card.getByRole('button', { name: /detail button/ }),
		page.getByRole('contentinfo').getByRole('link', { name: 'SvelteKit' }),
		page.getByRole('contentinfo').getByRole('link', { name: /thesession/ })
	];
	const boxes = [];
	for (const control of controls) {
		await expect(control).toBeVisible();
		boxes.push(await control.boundingBox());
	}
	return boxes;
}

test.describe('on a phone', () => {
	test.use({ viewport: { width: 390, height: 844 }, hasTouch: true, isMobile: true });

	test('the controls of a track card are 44 px high and do not overlap', async ({ page }) => {
		const boxes = await controlBoxes(page);
		for (const box of boxes) expect(box.height).toBeGreaterThanOrEqual(44);
		for (const [i, a] of boxes.entries()) {
			for (const b of boxes.slice(i + 1)) {
				const overlaps =
					a.x < b.x + b.width - 0.5 &&
					b.x < a.x + a.width - 0.5 &&
					a.y < b.y + b.height - 0.5 &&
					b.y < a.y + a.height - 0.5;
				expect(overlaps).toBe(false);
			}
		}
	});
});

test.describe('on a desktop', () => {
	test.use({ viewport: { width: 1280, height: 800 } });

	test('the controls of a track card are at least 24 px square', async ({ page }) => {
		// A hair under 24 is a rounding of the layout, not a smaller target
		for (const box of await controlBoxes(page)) {
			expect(box.height).toBeGreaterThanOrEqual(23.9);
			expect(box.width).toBeGreaterThanOrEqual(23.9);
		}
	});
});
