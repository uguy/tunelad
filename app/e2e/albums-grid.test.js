import { expect, test } from './fixtures.js';
import { audio } from './media-api.js';
import { emit, fakeLiveStream } from './live-stream.js';

// UI-only tests for the track spec's "Albums are shown as a cover grid" and "The Album page": the REST API is mocked
// with page.route.
const ALICE = { id: 'account-alice', displayName: 'Alice Liddell', admin: false };

const item = (id, title, artist, trackCount, playableTrackCount, extra = {}) => ({
	id,
	title,
	artist,
	artistId: `artist-${id}`,
	coverUrl: null,
	releaseDate: '2018-09-14',
	trackCount,
	playableTrackCount,
	tracks: [],
	...extra
});

const ARC = item('arc', 'Arc', 'Michael McGoldrick', 3, 3, { coverUrl: '/api/albums/arc/cover' });
const LIGHT = item('light', 'At First Light', 'McGoldrick & Molloy', 8, 3, {
	releaseDate: '2002-01-01'
});
const FRANKIE = item('frankie', 'Frankie Goes to Town', 'Frankie Gavin', 4, 0, {
	releaseDate: '1993-06-01'
});
const FIRE = item('fire', 'Playing with Fire', 'Dervish', 2, 2, { releaseDate: null });
const ALL = [ARC, LIGHT, FRANKIE, FIRE];

const track = (id, title, position, extra = {}) => ({
	id,
	title,
	artist: 'Michael McGoldrick',
	album: 'Arc',
	format: 'MP3',
	catalogue: false,
	albumId: 'arc',
	albumPosition: position,
	durationSeconds: 200 + position,
	tags: [],
	owner: { id: 'account-bob', displayName: 'Bob Smith' },
	performances: [
		{
			position: 1,
			tuneId: `tune-${id}`,
			tuneName: `${title} (tune)`,
			danceType: 'jig',
			startOffsetSeconds: 0
		}
	],
	...extra
});
const T1 = track('t1', 'Five and Drive', 1);
const T2 = track('t2', 'Wassalou River', 2);
const T3 = track('t3', 'Trip to Nova Scotia', 3, {
	format: null,
	catalogue: true,
	durationSeconds: null
});
const T4 = track('t4', 'Miss Catherine', 4);
const ARC_WHOLE = {
	...ARC,
	description: 'Recorded live in Dublin.',
	trackCount: 4,
	playableTrackCount: 3,
	durationSeconds: 3 * 200 + 6,
	tracks: [T1, T2, T3, T4]
};

async function mockApi(page, context, { account = ALICE, albums = ALL } = {}) {
	await context.addCookies([
		{ name: 'XSRF-TOKEN', value: 'csrf-123', url: 'http://localhost:4173' }
	]);
	const state = { listed: [], attached: [], fetched: [] };
	await page.route('**/api/me', (route) =>
		account ? route.fulfill({ json: account }) : route.fulfill({ status: 401 })
	);
	await page.route(/\/api\/albums(\?.*)?$/, (route) => {
		state.listed.push(new URL(route.request().url()).search);
		return route.fulfill({ json: { items: albums, nextCursor: null } });
	});
	await page.route(/\/api\/albums\/arc$/, (route) => {
		state.fetched.push(route.request().url());
		return route.fulfill({ json: state.whole ?? ARC_WHOLE });
	});
	await page.route('**/api/tracks/comment-counts*', (route) => route.fulfill({ json: {} }));
	await page.route('**/api/tracks/*/waveform', (route) =>
		route.fulfill({ json: { status: 'FAILED', peaks: [] } })
	);
	await page.route(/\/api\/tracks\/t\d$/, (route) => {
		const id = route.request().url().split('/').pop();
		const found = ARC_WHOLE.tracks.find((t) => t.id === id);
		return found ? route.fulfill({ json: found }) : route.fulfill({ status: 404 });
	});
	await page.route('**/api/tracks/*/comments', (route) => route.fulfill({ json: [] }));
	await page.route('**/api/tracks/t3/audio', (route) => {
		state.attached.push(route.request().postData()?.includes('filename="take.mp3"') ?? false);
		return route.fulfill({ json: { ...T3, catalogue: false, format: 'MP3' } });
	});
	await page.route('**/api/tracks/*/play', (route) =>
		route.fulfill({
			status: 200,
			headers: { 'Content-Type': 'audio/mpeg' },
			body: Buffer.alloc(16)
		})
	);
	return state;
}

const cards = (page) => page.getByTestId('album-card');
const titles = (page) => page.getByTestId('album-title');

// --- Requirement: Albums are shown as a cover grid --------------------------------------------

test('the albums are a grid of covers with title, year and artist, and a badge when audio is missing', async ({
	page,
	context
}) => {
	await mockApi(page, context);
	await page.goto('/albums');

	await expect(titles(page)).toHaveText(ALL.map((a) => a.title));
	await expect(cards(page).nth(0)).toContainText('2018 · Michael McGoldrick');
	await expect(cards(page).nth(3)).toContainText('Dervish');
	await expect(cards(page).nth(3)).not.toContainText('·');
	await expect(cards(page).nth(0).locator('img')).toHaveAttribute('src', '/api/albums/arc/cover');
	// no cover: a flat tonal tile with the initials stands in
	await expect(cards(page).nth(1).locator('img')).toHaveCount(0);
	await expect(cards(page).nth(1).getByTestId('album-cover')).toHaveCSS('background-image', 'none');
	await expect(cards(page).nth(0).getByTestId('audio-badge')).toHaveCount(0);
	await expect(cards(page).nth(1).getByTestId('audio-badge')).toHaveText('3 of 8 with audio');
	await expect(cards(page).nth(2).getByTestId('audio-badge')).toHaveText('No audio yet');
	await expect(page.getByRole('link', { name: /Arc/ }).first()).toHaveAttribute(
		'href',
		'/albums/arc'
	);
});

test('the Missing audio chip lists the albums without audio, and not the complete ones', async ({
	page,
	context
}) => {
	await mockApi(page, context);
	await page.goto('/albums');
	await expect(page.getByRole('button', { name: 'All', exact: true })).toHaveAttribute(
		'aria-pressed',
		'true'
	);

	await page.getByRole('button', { name: 'Missing audio' }).click();

	await expect(titles(page)).toHaveText(['At First Light', 'Frankie Goes to Town']);
	await expect(page.getByRole('button', { name: 'Missing audio' })).toHaveAttribute(
		'aria-pressed',
		'true'
	);
	await expect(cards(page).filter({ hasText: 'Frankie Goes to Town' })).toContainText(
		'No audio yet'
	);

	await page.getByRole('button', { name: 'Complete' }).click();
	await expect(titles(page)).toHaveText(['Arc', 'Playing with Fire']);
});

test('the filter finds albums by title or artist', async ({ page, context }) => {
	await mockApi(page, context);
	await page.goto('/albums');

	await page.getByLabel('Filter by title or artist').fill('mcgoldrick');
	await expect(titles(page)).toHaveText(['Arc', 'At First Light']);

	await page.getByLabel('Filter by title or artist').fill('frankie town');
	await expect(titles(page)).toHaveText(['Frankie Goes to Town']);

	await page.getByLabel('Filter by title or artist').fill('nothing like this');
	await expect(titles(page)).toHaveCount(0);
	await expect(
		page.getByRole('heading', { name: 'No results for "nothing like this"' })
	).toBeVisible();
});

// --- Scenario: Play an Album ------------------------------------------------------------------

test("a card's play button queues the album's tracks with audio and plays the first", async ({
	page,
	context
}) => {
	const state = await mockApi(page, context);
	await page.goto('/albums');

	await page.getByRole('button', { name: 'Play Arc' }).click();

	await expect(audio(page)).toHaveAttribute('src', '/api/tracks/t1/play');
	expect(state.fetched).toHaveLength(1);
	// the Catalogue Track is not queued: next goes from the second track to the fourth
	await page
		.getByRole('region', { name: 'player' })
		.getByRole('button', { name: 'Next track' })
		.click();
	await expect(audio(page)).toHaveAttribute('src', '/api/tracks/t2/play');
	await page
		.getByRole('region', { name: 'player' })
		.getByRole('button', { name: 'Next track' })
		.click();
	await expect(audio(page)).toHaveAttribute('src', '/api/tracks/t4/play');
});

test('the play button is reached with the keyboard', async ({ page, context }) => {
	await mockApi(page, context);
	await page.goto('/albums');

	await page.getByRole('button', { name: 'Play Arc' }).focus();
	await expect(page.getByRole('button', { name: 'Play Arc' })).toBeVisible();
	await page.keyboard.press('Enter');

	await expect(audio(page)).toHaveAttribute('src', '/api/tracks/t1/play');
});

test('an album with no audio has nothing to play', async ({ page, context }) => {
	await mockApi(page, context);
	await page.goto('/albums');

	await expect(page.getByRole('button', { name: 'Play Frankie Goes to Town' })).toBeDisabled();
});

test('an album change refreshes the grid', async ({ page, context }) => {
	await fakeLiveStream(page);
	const state = await mockApi(page, context);
	await page.goto('/albums');
	await expect(titles(page)).toHaveCount(4);
	expect(state.listed).toHaveLength(1);

	await emit(page, 'album.changed', 'arc');

	await expect.poll(() => state.listed.length).toBe(2);
});

test('the add button is for logged-in accounts', async ({ page, context }) => {
	await mockApi(page, context);
	await page.goto('/albums');
	await expect(page.getByRole('link', { name: 'Add an album' })).toBeVisible();
});

test('anonymous visitors have no add button', async ({ page, context }) => {
	await mockApi(page, context, { account: null });
	await page.goto('/albums');
	await expect(titles(page)).toHaveCount(4);
	await expect(page.getByRole('link', { name: 'Add an album' })).toHaveCount(0);
});

// --- Requirement: The Album page --------------------------------------------------------------

test('the Album page shows the cover, header, description and the tracks as rows with their tunes', async ({
	page,
	context
}) => {
	await mockApi(page, context);
	await page.goto('/albums/arc');

	await expect(page.getByRole('heading', { level: 1 })).toHaveText('Arc');
	await expect(page.getByRole('img', { name: /Arc cover/ })).toHaveAttribute(
		'src',
		'/api/albums/arc/cover'
	);
	const header = page.getByTestId('album-header');
	await expect(header.getByRole('link', { name: 'Michael McGoldrick' })).toHaveAttribute(
		'href',
		'/artists/artist-arc'
	);
	await expect(header).toContainText(/September 14, 2018|14 September 2018/);
	await expect(header).toContainText('4 tracks');
	await expect(header).toContainText('10 min');
	await expect(header).toContainText('1 without audio');
	await expect(page.getByText('Recorded live in Dublin.')).toBeVisible();

	await expect(page.getByTestId('track-title')).toHaveText([
		'Five and Drive',
		'Wassalou River',
		'Trip to Nova Scotia',
		'Miss Catherine'
	]);
	await expect(page.getByTestId('track-t1').getByTestId('track-tunes')).toContainText(
		'Five and Drive (tune)'
	);
});

test('the Album page plays its tracks in order from the play button', async ({ page, context }) => {
	await mockApi(page, context);
	await page.goto('/albums/arc');

	await page.getByRole('button', { name: 'Play album' }).click();

	await expect(audio(page)).toHaveAttribute('src', '/api/tracks/t1/play');
});

// Scenario: Placeholder row
test('a Catalogue Track is a dashed row, "No audio yet", with "Attach audio" for alice', async ({
	page,
	context
}) => {
	const state = await mockApi(page, context);
	await page.goto('/albums/arc');

	const row = page.getByTestId('track-t3');
	await expect(row).toContainText('No audio yet');
	await expect(row.locator('article')).toHaveClass(/border-dashed/);
	await expect(page.getByTestId('track-t1').locator('article')).not.toHaveClass(/border-dashed/);
	await expect(page.getByRole('button', { name: /Attach audio/ })).toHaveCount(1);

	// the file chosen goes to the Catalogue Track, then the page is read again
	await row.locator('input[type=file]').setInputFiles({
		name: 'take.mp3',
		mimeType: 'audio/mpeg',
		buffer: Buffer.alloc(1024)
	});
	await expect.poll(() => state.attached).toEqual([true]);
	await expect.poll(() => state.fetched.length).toBeGreaterThan(1);
});

test('the actions are offered to a logged-in account', async ({ page, context }) => {
	await mockApi(page, context);
	await page.goto('/albums/arc');

	await expect(page.getByRole('button', { name: 'Edit album' })).toBeVisible();
	await expect(page.getByRole('button', { name: 'Add tracks' })).toBeVisible();
});

// The Album edit dialog (see albums-edit.test.js) opens from these two buttons, on the tab each asks for
test('"Edit album" and "Add tracks" ask for the dialog on their tab', async ({ page, context }) => {
	await mockApi(page, context);
	await page.goto('/albums/arc');
	await expect(page.locator('[data-editing]')).toHaveCount(0);

	await page.getByRole('button', { name: 'Edit album' }).click();
	await expect(page.locator('[data-editing="details"]')).toHaveCount(1);
	await expect(page.getByRole('tab', { name: 'Name & details' })).toHaveAttribute(
		'aria-selected',
		'true'
	);
	await page.keyboard.press('Escape');
	await expect(page.locator('[data-editing]')).toHaveCount(0);

	await page.getByRole('button', { name: 'Add tracks' }).click();
	await expect(page.getByRole('tab', { name: /^Tracks/ })).toHaveAttribute('aria-selected', 'true');
	await expect(page.locator('[data-editing="tracks"]')).toHaveCount(1);
});

// Scenario: Anonymous visitor
test('an anonymous visitor is offered no "Edit album", "Add tracks" or "Attach audio"', async ({
	page,
	context
}) => {
	await mockApi(page, context, { account: null });
	await page.goto('/albums/arc');

	await expect(page.getByRole('heading', { level: 1 })).toHaveText('Arc');
	await expect(page.getByTestId('track-t3')).toContainText('No audio yet');
	await expect(page.getByRole('button', { name: 'Edit album' })).toHaveCount(0);
	await expect(page.getByRole('button', { name: 'Add tracks' })).toHaveCount(0);
	await expect(page.getByRole('button', { name: /Attach audio/ })).toHaveCount(0);
	await expect(page.getByRole('button', { name: 'Play album' })).toBeVisible();
});

test('an album with no tracks says so', async ({ page, context }) => {
	const state = await mockApi(page, context);
	state.whole = {
		...ARC_WHOLE,
		description: null,
		tracks: [],
		trackCount: 0,
		playableTrackCount: 0
	};
	await page.goto('/albums/arc');

	await expect(page.getByText('This album has no tracks yet.')).toBeVisible();
	await expect(page.getByRole('button', { name: 'Add tracks' })).toBeVisible();
});
