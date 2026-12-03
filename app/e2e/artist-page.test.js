import { expect, test } from './fixtures.js';
import { emit, fakeLiveStream } from './live-stream.js';

// UI-only tests for the track spec's "The Artist page" and the Artist links: the REST API is mocked with page.route.
const ALICE = { id: 'account-alice', displayName: 'Alice Liddell', admin: false };

const MICHAEL = {
	id: 'michael',
	name: 'Michael McGoldrick',
	kind: 'musician',
	members: [],
	bands: [
		{ id: 'lunasa', name: 'Lúnasa', from: 2003, until: 2008 },
		{ id: 'fusion', name: 'Fusion Folk Trio' }
	],
	instruments: ['flute', 'uilleann pipes'],
	origin: 'Manchester',
	activeSince: 1990,
	bio: null,
	website: 'https://mcgoldrick.example',
	trackCount: 2,
	albumCount: 1,
	tuneCount: 3,
	completeness: 0.8,
	topTunes: [
		{ id: 'tune-kesh', name: 'The Kesh', danceType: 'jig', trackCount: 2 },
		{ id: 'tune-cooleys', name: "Cooley's", danceType: 'reel', trackCount: 1 }
	]
};
const LUNASA = {
	...MICHAEL,
	id: 'lunasa',
	name: 'Lúnasa',
	kind: 'band',
	bands: [],
	members: [
		{ id: 'michael', name: 'Michael McGoldrick', from: 2003, until: 2008 },
		{ id: 'trevor', name: 'Trevor Hutchinson' }
	],
	albumCount: 0,
	trackCount: 0
};
const ARC = {
	id: 'arc',
	title: 'Arc',
	artist: 'Michael McGoldrick',
	artistId: 'michael',
	releaseDate: '2018-09-14',
	trackCount: 2,
	playableTrackCount: 2
};
const track = (id, title, extra = {}) => ({
	id,
	title,
	artist: 'Michael McGoldrick',
	format: 'MP3',
	catalogue: false,
	durationSeconds: 200,
	tags: [],
	performances: [
		{ position: 1, tuneId: `tune-${id}`, tuneName: `${title} (tune)`, startOffsetSeconds: 0 }
	],
	...extra
});
const T1 = track('t1', 'Five and Drive');
const T2 = track('t2', 'Wassalou River');

async function mockApi(
	page,
	{ account = ALICE, artists = [MICHAEL, LUNASA], albums = [ARC] } = {}
) {
	await page.route('**/api/me', (route) =>
		account ? route.fulfill({ json: account }) : route.fulfill({ status: 401 })
	);
	await page.route(/\/api\/artists\/([^/?]+)$/, (route) => {
		const id = route.request().url().split('/').pop();
		const found = artists.find((a) => a.id === id);
		return found ? route.fulfill({ json: found }) : route.fulfill({ status: 404 });
	});
	await page.route(/\/api\/artists\/michael\/albums$/, (route) => route.fulfill({ json: albums }));
	await page.route(/\/api\/artists\/lunasa\/albums$/, (route) => route.fulfill({ json: [] }));
	await page.route(/\/api\/artists\/michael\/tracks(\?.*)?$/, (route) =>
		route.fulfill({ json: { items: [T1, T2], nextCursor: null } })
	);
	await page.route(/\/api\/artists\/lunasa\/tracks(\?.*)?$/, (route) =>
		route.fulfill({ json: { items: [], nextCursor: null } })
	);
	await page.route('**/api/tracks/comment-counts*', (route) => route.fulfill({ json: {} }));
	await page.route('**/api/tracks/*/waveform', (route) =>
		route.fulfill({ json: { status: 'FAILED', peaks: [] } })
	);
	await page.route('**/api/tracks/*/play', (route) =>
		route.fulfill({
			status: 200,
			headers: { 'Content-Type': 'audio/mpeg' },
			body: Buffer.alloc(16)
		})
	);
}

test('the page shows the name, kind, counts, Albums, Tracks with their Tunes and the Tunes played most', async ({
	page
}) => {
	await mockApi(page);
	await page.goto('/artists/michael');
	await expect(page.getByRole('heading', { level: 1, name: 'Michael McGoldrick' })).toBeVisible();
	const header = page.getByTestId('artist-header');
	await expect(header.getByTestId('artist-kind')).toHaveText('Musician');
	await expect(header.getByTestId('artist-facts')).toContainText(
		'2 tracks·1 album·3 tunes·flute, uilleann pipes·Manchester'
	);
	await expect(header.getByTestId('artist-initials')).toHaveText('MM');
	await expect(
		page.getByRole('list', { name: /^albums of/ }).getByTestId('album-title')
	).toHaveText('Arc');
	await expect(page.getByTestId('track-t1')).toBeVisible();
	await expect(page.getByTestId('track-t1').getByTestId('track-tunes')).toHaveText(
		'Five and Drive (tune)'
	);
	const tunes = page.getByRole('list', { name: /tunes played most/ });
	await expect(tunes.getByRole('link', { name: /The Kesh/ })).toHaveAttribute(
		'href',
		'/tunes/tune-kesh'
	);
	for (const name of ['Albums', 'Tracks', 'Tunes played most', 'About', 'Member of']) {
		await expect(page.getByRole('heading', { level: 2, name, exact: true })).toBeVisible();
	}
});

test('the photo is shown when there is one', async ({ page }) => {
	await mockApi(page, {
		artists: [{ ...MICHAEL, photoUrl: '/api/artists/michael/photo' }, LUNASA]
	});
	await page.goto('/artists/michael');
	await expect(page.getByRole('img', { name: 'Michael McGoldrick photo' })).toHaveAttribute(
		'src',
		'/api/artists/michael/photo'
	);
});

test('play queues every Track with audio and shuffle plays them too', async ({ page }) => {
	await mockApi(page);
	await page.goto('/artists/michael');
	await page.getByRole('button', { name: 'Play Michael McGoldrick' }).click();
	await expect(page.getByTestId('player-artist')).toHaveText('Michael McGoldrick');
	await expect(page.getByTestId('player-artist').getByRole('link')).toHaveAttribute(
		'href',
		'/artists/michael'
	);
	await page.getByRole('button', { name: 'Shuffle' }).click();
	await expect(page.getByTestId('player-artist')).toBeVisible();
});

test('About shows "+ Add a short bio" to alice and it calls the same handler as Edit details', async ({
	page
}) => {
	await mockApi(page);
	await page.goto('/artists/michael');
	const about = page.getByTestId('artist-about');
	await expect(about.getByTestId('about-origin')).toHaveText('Manchester');
	await expect(about.getByTestId('about-active')).toHaveText('since 1990');
	await expect(about.getByRole('link', { name: 'https://mcgoldrick.example' })).toBeVisible();
	await expect(about.getByRole('button', { name: '+ Add a short bio' })).toBeVisible();
	const section = page.locator('section[data-editing]');
	await expect(section).toHaveCount(0);
	await about.getByRole('button', { name: '+ Add a short bio' }).click();
	await expect(page.locator('section[data-editing="details"]')).toHaveCount(1);
});

test('Edit details sets the editor state', async ({ page }) => {
	await mockApi(page);
	await page.goto('/artists/michael');
	await page.getByRole('button', { name: 'Edit details' }).click();
	await expect(page.locator('section[data-editing="details"]')).toHaveCount(1);
});

test('an anonymous visitor is offered no "Edit details" and no "+ Add…"', async ({ page }) => {
	await mockApi(page, { account: null });
	await page.goto('/artists/michael');
	await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
	await expect(page.getByRole('button', { name: 'Edit details' })).toHaveCount(0);
	await expect(page.getByRole('button', { name: /^\+ Add/ })).toHaveCount(0);
	await expect(page.getByTestId('about-bio')).toHaveCount(0);
});

test('a Band lists its Members, each linking to its page, with their years', async ({ page }) => {
	await mockApi(page);
	await page.goto('/artists/lunasa');
	const members = page.getByTestId('artist-members');
	await expect(members.getByRole('heading', { level: 2, name: 'Members' })).toBeVisible();
	await expect(members.getByRole('listitem')).toHaveCount(2);
	await expect(members.getByRole('link', { name: 'Michael McGoldrick' })).toHaveAttribute(
		'href',
		'/artists/michael'
	);
	await expect(members).toContainText('2003 – 2008');
	await members.getByRole('link', { name: 'Trevor Hutchinson' }).click();
	await expect(page).toHaveURL(/\/artists\/trevor$/);
});

test('a Musician lists the bands it belongs to', async ({ page }) => {
	await mockApi(page);
	await page.goto('/artists/michael');
	const bands = page.getByTestId('artist-members');
	await expect(bands.getByRole('link', { name: 'Lúnasa' })).toHaveAttribute(
		'href',
		'/artists/lunasa'
	);
	await expect(bands).toContainText('2003 – 2008');
	await expect(bands.getByRole('button', { name: '+ Add a band' })).toBeVisible();
});

test('an Artist without Albums shows "No albums yet"', async ({ page }) => {
	await mockApi(page);
	await page.goto('/artists/lunasa');
	await expect(page.getByRole('heading', { name: 'No albums yet' })).toBeVisible();
});

test('an Account can "Search the net" from the empty Albums state', async ({ page }) => {
	let enriched = 0;
	await mockApi(page);
	await page.route('**/api/artists/lunasa/enrich', (route) => {
		enriched++;
		return route.fulfill({ json: { filled: [], sources: {}, unreachable: [] } });
	});
	await page.goto('/artists/lunasa');

	const empty = page.getByRole('region', { name: 'Albums' });
	await expect(empty.getByRole('heading', { name: 'No albums yet' })).toBeVisible();
	await empty.getByRole('button', { name: 'Search the net' }).click();

	await expect(empty.getByRole('status').filter({ hasText: 'Nothing found' })).toBeVisible();
	await expect(empty.getByRole('button', { name: 'Search the net' })).toBeEnabled();
	expect(enriched).toBe(1);
});

test('an anonymous visitor is not offered "Search the net" on an Artist without Albums', async ({
	page
}) => {
	await mockApi(page, { account: null });
	await page.goto('/artists/lunasa');

	await expect(page.getByRole('heading', { name: 'No albums yet' })).toBeVisible();
	await expect(page.getByRole('button', { name: 'Search the net' })).toHaveCount(0);
});

test('an unknown Artist is not found', async ({ page }) => {
	await mockApi(page);
	await page.goto('/artists/nobody');
	await expect(page.getByRole('heading', { level: 1, name: 'Artist not found' })).toBeVisible();
});

test('the Artist names of the rows link to its page', async ({ page }) => {
	await mockApi(page);
	await page.goto('/artists/michael');
	await expect(
		page.getByTestId('track-t1').getByTestId('track-artist').getByRole('link')
	).toHaveAttribute('href', '/artists/michael');
});

test('an artist.changed event reloads the page', async ({ page }) => {
	await fakeLiveStream(page);
	const artists = [MICHAEL, LUNASA];
	await mockApi(page, { artists });
	await page.goto('/artists/michael');
	await expect(page.getByTestId('about-origin')).toHaveText('Manchester');
	artists[0] = { ...MICHAEL, origin: 'Leeds' };
	await emit(page, 'artist.changed', 'michael');
	await expect(page.getByTestId('about-origin')).toHaveText('Leeds');
});
