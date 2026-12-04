import { expect, test } from './fixtures.js';

// UI-only tests for the track spec's rows, views, expander and selection: the REST API is mocked with page.route.
const ALICE = { id: 'account-alice', displayName: 'Alice Liddell', admin: false };

const perf = (position, tuneName, danceType, startOffsetSeconds, key, identification) => ({
	position,
	tuneId: `tune-${position}`,
	tuneName,
	danceType,
	startOffsetSeconds,
	key,
	identification
});

const track = (id, title, extra = {}) => ({
	id,
	title,
	description: null,
	artist: null,
	album: null,
	format: 'MP3',
	tags: [],
	owner: { id: ALICE.id, displayName: ALICE.displayName },
	...extra
});

const MAGGIE = track('track-1', 'Drowsy Maggie', {
	artist: 'Dervish',
	album: 'Playing with Fire',
	description: 'Recorded live',
	tags: ['reel', 'flute']
});
const MAGGIE_WHOLE = {
	...MAGGIE,
	performances: [
		perf(1, 'Drowsy Maggie', 'reel', 0, 'Em', 'identified'),
		perf(2, 'The Rakes of Kildare', 'reel', 124, 'D')
	]
};
const KESH = track('track-2', 'The Kesh', { artist: 'Matt Molloy' });
const KESH_WHOLE = {
	...KESH,
	performances: [
		perf(1, "Cooley's", 'reel', 0),
		perf(2, 'The Kesh', 'jig', 95.5),
		perf(3, "Morrison's", 'jig', 190)
	]
};
const MYSTERY = track('track-3', 'Mystery', { artist: null });
const MYSTERY_WHOLE = {
	...MYSTERY,
	performances: [
		perf(1, "Cooley's", 'reel', 0),
		{ position: 2, listedName: 'Mystery Jig', startOffsetSeconds: 60 }
	]
};
const CATALOGUE = track('track-4', 'Mossy Banks', { catalogue: true, format: null });
const CATALOGUE_WHOLE = {
	...CATALOGUE,
	performances: [{ ...perf(1, 'Mossy Banks', 'jig', 30), tuneId: 'tune-9' }]
};

const LISTED = [MAGGIE, KESH, MYSTERY, CATALOGUE];
const WHOLES = Object.fromEntries(
	[MAGGIE_WHOLE, KESH_WHOLE, MYSTERY_WHOLE, CATALOGUE_WHOLE].map((t) => [t.id, t])
);

/** Opens the Tracks page with the API mocked; `account` is who is logged in (nobody for the anonymous visitor). */
async function openTracks(page, context, { account = ALICE, tracks = LISTED } = {}) {
	const waveformAsks = [];
	await page.route('**/api/tracks/*/waveform', (route) => {
		waveformAsks.push(route.request().url());
		return route.fulfill({ json: { status: 'FAILED', peaks: [] } });
	});
	await page.route('**/api/tracks/*/comments*', (route) =>
		route.fulfill({ json: { items: [], nextCursor: null } })
	);
	await page.route('**/api/tracks/comment-counts*', (route) => route.fulfill({ json: {} }));
	await page.route('**/api/me/favourites/ids', (route) => route.fulfill({ json: [] }));
	await page.route('**/api/me/playlists*', (route) =>
		route.fulfill({ json: { items: [], nextCursor: null } })
	);
	await context.addCookies([
		{ name: 'XSRF-TOKEN', value: 'csrf-123', url: 'http://localhost:4173' }
	]);
	await page.route('**/api/me', (route) =>
		account ? route.fulfill({ json: account }) : route.fulfill({ status: 401 })
	);
	await page.route('**/api/tracks/search*', (route) =>
		route.fulfill({ json: { items: tracks, nextCursor: null } })
	);
	await page.route(/\/api\/tracks\/track-\d$/, (route) => {
		const id = route.request().url().split('/').pop();
		return route.fulfill({ json: WHOLES[id] });
	});
	await page.route('**/api/tracks/*/play', (route) => route.fulfill({ status: 404 }));
	await page.goto('/tracks');
	await expect(page.getByTestId('track-track-1')).toBeVisible();
	return { waveformAsks };
}

const row = (page, id) => page.getByTestId(`track-${id}`);

test.describe('rows', () => {
	test('an Artist name links to its page when the Artist id is known, in the list and in search results', async ({
		page,
		context
	}) => {
		await openTracks(page, context, {
			tracks: [{ ...MAGGIE, artistId: 'artist-dervish' }, KESH]
		});

		const link = row(page, 'track-1').getByRole('link', { name: 'Dervish' });
		await expect(link).toHaveAttribute('href', '/artists/artist-dervish');
		// No id: the name stays plain text
		await expect(row(page, 'track-2').getByRole('link', { name: 'Matt Molloy' })).toHaveCount(0);
		await expect(row(page, 'track-2').getByTestId('track-meta')).toContainText('Matt Molloy');

		// A search result is a row of the same kind
		await page.getByRole('search').getByRole('searchbox').fill('dervish');
		await expect(row(page, 'track-1').getByRole('link', { name: 'Dervish' })).toHaveAttribute(
			'href',
			'/artists/artist-dervish'
		);
	});

	test('a row has the title above the Artist, the Album, and the Tunes on its second line', async ({
		page,
		context
	}) => {
		const { waveformAsks } = await openTracks(page, context);

		const maggie = row(page, 'track-1');
		await expect(maggie.getByTestId('track-title')).toHaveText('Drowsy Maggie');
		await expect(maggie.getByTestId('track-meta')).toHaveText(
			'Dervish·reel·Drowsy Maggie, The Rakes of Kildare'
		);
		await expect(maggie.getByTestId('track-album')).toHaveText('Playing with Fire');
		const [title, meta] = await Promise.all([
			maggie.getByTestId('track-title').boundingBox(),
			maggie.getByTestId('track-meta').boundingBox()
		]);
		expect(title.y).toBeLessThan(meta.y);

		// More than two Tunes: the first two, and how many more; the Dance types once each
		await expect(row(page, 'track-2').getByTestId('track-meta')).toHaveText(
			"Matt Molloy·reel · jig·Cooley's, The Kesh +1"
		);
		// No Artist and no Album: no empty line and a dash
		await expect(row(page, 'track-3').getByTestId('track-album')).toHaveText('—');
		await expect(row(page, 'track-3').getByTestId('track-meta')).toHaveText(
			"reel·Cooley's, Mystery Jig"
		);
		expect(waveformAsks).toEqual([]);
		await expect(page.getByTestId('waveform')).toHaveCount(0);
		await expect(page.getByTestId('waveform-placeholder')).toHaveCount(0);
	});

	test('a Catalogue Track says it has no audio, and cannot be played', async ({
		page,
		context
	}) => {
		await openTracks(page, context);

		await expect(row(page, 'track-4').getByTestId('no-audio')).toBeVisible();
		await expect(row(page, 'track-4').getByRole('button', { name: /^play track/ })).toBeDisabled();
	});

	test('every icon-only control is named by its action and the track', async ({
		page,
		context
	}) => {
		await openTracks(page, context);
		const maggie = row(page, 'track-1');

		await expect(
			maggie.getByRole('button', { name: 'Add Drowsy Maggie to favourites' })
		).toBeVisible();
		await expect(
			maggie.getByRole('button', { name: 'Add Drowsy Maggie to a playlist' })
		).toBeVisible();
		await expect(
			maggie.getByRole('button', { name: 'More actions for Drowsy Maggie' })
		).toBeVisible();
	});

	test('the controls are 44 px high, and the loaded row is marked', async ({ page, context }) => {
		await openTracks(page, context);
		const maggie = row(page, 'track-1');

		for (const name of [
			/^play track/,
			/^Add Drowsy Maggie to favourites/,
			/^Add Drowsy Maggie to a playlist/,
			/^More actions for/,
			/detail button/
		]) {
			const box = await maggie.getByRole('button', { name }).boundingBox();
			expect(box.height).toBeGreaterThanOrEqual(44);
			expect(box.width).toBeGreaterThanOrEqual(44);
		}

		await maggie.getByRole('button', { name: 'play track Drowsy Maggie button' }).click();
		// The pause button is covered by the unit tests: the mocked audio cannot play, so it would flip back
		await expect(maggie.locator('[data-loaded]')).toHaveCount(1);
		await expect(row(page, 'track-2').locator('[data-loaded]')).toHaveCount(0);
	});

	test('the second line is truncated on a phone too', async ({ page, context }) => {
		await page.setViewportSize({ width: 400, height: 800 });
		await openTracks(page, context);

		const meta = row(page, 'track-2').getByTestId('track-meta');
		await expect(meta).toBeVisible();
		const [box, height] = await Promise.all([
			meta.boundingBox(),
			meta.evaluate((e) => parseFloat(getComputedStyle(e).lineHeight))
		]);
		expect(box.height).toBeLessThanOrEqual(height + 1);
		expect(box.x + box.width).toBeLessThanOrEqual(400);
		expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(
			400
		);
	});
});

test.describe('List and Compact views', () => {
	test('Compact is one line per Track with a Tunes column', async ({ page, context }) => {
		await openTracks(page, context);

		await page.getByRole('button', { name: 'Compact' }).click();

		await expect(page.getByRole('button', { name: 'Compact' })).toHaveAttribute(
			'aria-pressed',
			'true'
		);
		await expect(row(page, 'track-2').getByTestId('track-tunes-column')).toHaveText(
			"Cooley's · The Kesh · Morrison's"
		);
		// An unresolved Performance shows by the name its source listed
		await expect(row(page, 'track-3').getByTestId('track-tunes-column')).toHaveText(
			"Cooley's · Mystery Jig"
		);
		await expect(page.getByTestId('track-artwork')).toHaveCount(0);
		const article = row(page, 'track-2').locator('article');
		expect((await article.boundingBox()).height).toBeLessThanOrEqual(40);
		await expect(page.getByTestId('track-header')).toContainText('Tunes');
		// The controls of a Compact row are 36 px
		const heart = row(page, 'track-2').getByRole('button', { name: /to favourites/ });
		expect((await heart.boundingBox()).height).toBeGreaterThanOrEqual(36);
	});

	test('the choice is remembered', async ({ page, context }) => {
		await openTracks(page, context);
		await page.getByRole('button', { name: 'Compact' }).click();
		await expect(row(page, 'track-2').getByTestId('track-tunes-column')).toBeVisible();

		await page.reload();

		await expect(row(page, 'track-2').getByTestId('track-tunes-column')).toBeVisible();
		await expect(page.getByRole('button', { name: 'Compact' })).toHaveAttribute(
			'aria-pressed',
			'true'
		);

		await page.getByRole('button', { name: 'List', exact: true }).click();
		await page.reload();
		await expect(row(page, 'track-2').getByTestId('track-meta')).toBeVisible();
		await expect(page.getByTestId('track-tunes-column')).toHaveCount(0);
	});

	test('Compact behaves as List under 640 px, with the Tunes on the second line', async ({
		page,
		context
	}) => {
		await page.addInitScript(() => localStorage.setItem('tunelad.view', 'compact'));
		await page.setViewportSize({ width: 400, height: 800 });
		await openTracks(page, context);

		await expect(row(page, 'track-2').getByTestId('track-meta')).toContainText("Cooley's");
		await expect(page.getByTestId('track-tunes-column')).toHaveCount(0);
		await expect(page.getByRole('group', { name: 'View' })).toBeHidden();

		await page.setViewportSize({ width: 900, height: 800 });
		await expect(row(page, 'track-2').getByTestId('track-tunes-column')).toBeVisible();
	});
});

test.describe('the expander', () => {
	const open = async (page, title = 'Drowsy Maggie') => {
		await page.getByRole('button', { name: `show track ${title} detail button` }).click();
		return page.getByRole('list', { name: `tunes of ${title}` });
	};

	test('shows the Owner, tags, description and the Tunes in aligned columns', async ({
		page,
		context
	}) => {
		await openTracks(page, context);
		await expect(page.getByText('Recorded live')).toHaveCount(0);
		await expect(page.getByTestId('track-owner')).toHaveCount(0);

		const tunes = await open(page);

		await expect(page.getByTestId('track-owner')).toHaveText('Owner: Alice Liddell');
		await expect(page.getByRole('button', { name: '#flute' })).toBeVisible();
		await expect(page.getByText('Recorded live')).toBeVisible();
		const items = tunes.getByRole('listitem');
		await expect(items).toHaveCount(2);
		await expect(items.nth(0)).toContainText('key Em');
		await expect(items.nth(1)).toContainText('starts at 2:04');
		const [first, second] = await Promise.all(
			[0, 1].map((i) => items.nth(i).getByTestId('performance-start').boundingBox())
		);
		expect(Math.abs(first.x - second.x)).toBeLessThan(1);
		await expect(page.getByRole('button', { name: /^Comments/ })).toBeVisible();
		await expect(
			page.getByRole('button', { name: 'identify the tunes of Drowsy Maggie again' })
		).toBeVisible();
	});

	test('a tag filters the list', async ({ page, context }) => {
		await openTracks(page, context);
		const searches = [];
		page.on('request', (request) => {
			if (request.url().includes('/api/tracks/search')) searches.push(request.url());
		});
		await open(page);

		await page.getByRole('button', { name: '#flute' }).click();

		await expect.poll(() => searches.some((url) => url.includes('q=flute'))).toBe(true);
	});

	test('Comments open behind their own toggle', async ({ page, context }) => {
		await openTracks(page, context);
		await open(page);
		const toggle = page.getByRole('button', { name: /^Comments/ });
		await expect(toggle).toHaveAttribute('aria-expanded', 'false');

		await toggle.click();

		await expect(toggle).toHaveAttribute('aria-expanded', 'true');
		await expect(page.getByRole('region', { name: /Comments/ })).toBeVisible();
	});

	test('on a narrow screen the name is on one line, the offset, key and state on the next', async ({
		page,
		context
	}) => {
		await page.setViewportSize({ width: 400, height: 800 });
		await openTracks(page, context);
		const tunes = await open(page);

		const item = tunes.getByRole('listitem').first();
		const name = await item.getByRole('link', { name: 'Drowsy Maggie' }).boundingBox();
		const offset = await item.getByTestId('performance-start').boundingBox();
		const badge = item.locator('[data-identification]');
		const state = await badge.boundingBox();

		expect(offset.y).toBeGreaterThan(name.y + name.height - 2);
		expect(Math.abs(state.y - offset.y)).toBeLessThan(offset.height);
		// The state is not split over two lines
		expect(state.height).toBeLessThan(28);
		expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(
			400
		);
	});

	test('opening and closing does not move the title', async ({ page, context }) => {
		await openTracks(page, context);
		const title = row(page, 'track-1').getByTestId('track-title');
		const before = await title.boundingBox();

		await open(page);
		const during = await title.boundingBox();
		await page.getByRole('button', { name: 'show track Drowsy Maggie detail button' }).click();
		const after = await title.boundingBox();

		expect(during.x).toBe(before.x);
		expect(after.x).toBe(before.x);
		expect(after.y).toBe(before.y);
	});

	test('an offset plays the Track from there, starting it or moving it', async ({
		page,
		context
	}) => {
		await openTracks(page, context);
		await open(page);

		await page.getByRole('button', { name: 'Play The Rakes of Kildare from 2:04' }).click();
		await expect(page.locator('#player')).toHaveAttribute('src', '/api/tracks/track-1/play#t=124');

		// Already loaded: playback moves
		await page.getByRole('button', { name: 'Play Drowsy Maggie from 0:00' }).click();
		await expect(page.locator('#player')).toHaveAttribute('src', '/api/tracks/track-1/play#t=124');
	});

	test('the offsets of a Catalogue Track are plain text', async ({ page, context }) => {
		await openTracks(page, context);

		const tunes = await open(page, 'Mossy Banks');

		await expect(tunes.getByTestId('performance-start')).toContainText('0:30');
		await expect(tunes.getByRole('button', { name: /Play/ })).toHaveCount(0);
	});
});

test.describe('selection', () => {
	test('a checkbox shows on hover, and ticking three rows replaces the toolbar with the action bar', async ({
		page,
		context
	}) => {
		await openTracks(page, context);
		const box = row(page, 'track-1').getByRole('checkbox', { name: 'Select Drowsy Maggie' });
		await expect(box).toHaveCSS('opacity', '0');

		await row(page, 'track-1').hover();
		await expect(box).toHaveCSS('opacity', '1');

		await box.check();
		await row(page, 'track-2').getByRole('checkbox').check();
		await row(page, 'track-3').getByRole('checkbox').check();

		await expect(page.getByText('3 selected')).toBeVisible();
		await expect(page.getByRole('button', { name: 'To review' })).toHaveCount(0);
		await expect(page.getByRole('group', { name: 'View' })).toHaveCount(0);
		// While something is selected the boxes stay in view
		await expect(row(page, 'track-4').getByRole('checkbox')).toHaveCSS('opacity', '1');
	});

	test('shift-click selects the range from the last row', async ({ page, context }) => {
		await openTracks(page, context);
		await row(page, 'track-1').getByRole('checkbox').check();

		await row(page, 'track-3')
			.getByRole('checkbox')
			.click({ modifiers: ['Shift'] });

		await expect(page.getByText('3 selected')).toBeVisible();
		for (const id of ['track-1', 'track-2', 'track-3']) {
			await expect(row(page, id).getByRole('checkbox')).toBeChecked();
		}
		await expect(row(page, 'track-4').getByRole('checkbox')).not.toBeChecked();
	});

	test('Clear selection and Escape return the toolbar', async ({ page, context }) => {
		await openTracks(page, context);
		await row(page, 'track-1').getByRole('checkbox').check();
		await row(page, 'track-2').getByRole('checkbox').check();
		await expect(page.getByText('2 selected')).toBeVisible();

		await page.getByRole('button', { name: 'Clear selection' }).click();
		await expect(page.getByText('2 selected')).toHaveCount(0);
		await expect(page.getByRole('button', { name: 'To review' })).toBeVisible();

		await row(page, 'track-1').getByRole('checkbox').check();
		await page.keyboard.press('Escape');
		await expect(page.getByText('1 selected')).toHaveCount(0);
		await expect(page.getByRole('button', { name: 'To review' })).toBeVisible();
		await expect(row(page, 'track-1').getByRole('checkbox')).not.toBeChecked();
	});

	test('a new search clears the selection', async ({ page, context }) => {
		await openTracks(page, context);
		await row(page, 'track-1').getByRole('checkbox').check();
		await expect(page.getByText('1 selected')).toBeVisible();

		await page.getByRole('searchbox').fill('kesh');
		await page.getByRole('searchbox', { name: 'Find tracks' }).first().press('Enter');

		await expect(page.getByText('1 selected')).toHaveCount(0);
	});

	test('an anonymous visitor has no checkbox', async ({ page, context }) => {
		await openTracks(page, context, { account: null });

		await expect(row(page, 'track-1').getByTestId('track-title')).toBeVisible();
		await expect(page.getByRole('checkbox')).toHaveCount(0);
	});

	test.describe('on a phone', () => {
		test.use({ viewport: { width: 390, height: 844 }, hasTouch: true, isMobile: true });

		test('the checkbox is always there', async ({ page, context }) => {
			await openTracks(page, context);

			await expect(row(page, 'track-1').getByRole('checkbox')).toHaveCSS('opacity', '1');
		});
	});
});
