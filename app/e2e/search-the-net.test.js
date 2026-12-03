import { expect, test } from './fixtures.js';
import { emit, fakeLiveStream } from './live-stream.js';

// UI-only tests for "Search the net" (track spec: for an Album, an Artist and its dialog, a found bio is credited;
// tune spec: for a Tune; track spec: for a Track): the REST API is mocked with page.route.
const ALICE = { id: 'account-alice', displayName: 'Alice Liddell', admin: false };
const PNG = Buffer.from(
	'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==',
	'base64'
);

async function login(page, account = ALICE) {
	await page.route('**/api/me', (route) =>
		account ? route.fulfill({ json: account }) : route.fulfill({ status: 401 })
	);
}

/** A request that waits for the test to answer it, to look at the busy state. */
function held() {
	let release;
	const gate = new Promise((resolve) => (release = resolve));
	return { gate, release };
}

// --- Album ------------------------------------------------------------------------------------------------------

const track = (n, extra = {}) => ({
	id: `found-${n}`,
	title: `Found tune ${n}`,
	artist: 'Dervish',
	album: 'At the End of the Day',
	albumId: 'album-1',
	albumPosition: n,
	catalogue: true,
	tags: [],
	performances: [],
	...extra
});
const EIGHT = Array.from({ length: 8 }, (_, i) => track(i + 1));
const END_OF_DAY = {
	id: 'album-1',
	title: 'At the End of the Day',
	artist: 'Dervish',
	artistId: 'dervish',
	coverUrl: null,
	releaseDate: null,
	trackCount: 0,
	playableTrackCount: 0,
	tracks: []
};

async function mockAlbum(page, { album = END_OF_DAY, answer, account = ALICE } = {}) {
	const state = { album, enriched: 0 };
	await login(page, account);
	await page.route('**/api/me/favourites/ids', (route) => route.fulfill({ json: [] }));
	await page.route('**/api/tracks/comment-counts*', (route) => route.fulfill({ json: {} }));
	await page.route('**/api/albums/album-1/cover', (route) => route.fulfill({ status: 404 }));
	await page.route('**/api/albums/album-1', (route) => route.fulfill({ json: state.album }));
	await page.route('**/api/albums/album-1/enrich', async (route) => {
		state.enriched++;
		const result = await answer(state, route);
		if (result) return route.fulfill(result);
	});
	return state;
}

const SUMMARY = {
	tracksFound: 8,
	tracksAdded: 8,
	tunesAdded: 6,
	filled: ['releaseDate'],
	sources: ['musicbrainz'],
	unreachable: []
};

// Scenario: Search from the Album page
test('searching the net for an Album shows it is busy, then what was found and the new tracks', async ({
	page
}) => {
	const slow = held();
	await mockAlbum(page, {
		answer: async (state) => {
			await slow.gate;
			state.album = {
				...state.album,
				releaseDate: '1996-05-05',
				releaseDateSource: 'musicbrainz',
				trackCount: 8,
				tracks: EIGHT
			};
			return { json: SUMMARY };
		}
	});
	await page.goto('/albums/album-1');

	const button = page.getByRole('button', { name: 'Search the net' });
	await button.click();
	const busy = page.getByRole('button', { name: 'Searching the net…' });
	await expect(busy).toBeDisabled();
	await expect(busy).toHaveAttribute('aria-busy', 'true');

	slow.release();
	await expect(page.getByRole('status').filter({ hasText: 'Found' })).toHaveText(
		'Found: 8 tracks, 6 tunes, release date.'
	);
	await expect(page.getByRole('button', { name: 'Search the net' })).toBeEnabled();
	await expect(page.getByTestId('no-audio')).toHaveCount(8);
	// the release date found by a source says so; the declared facts do not
	await expect(page.getByTestId('album-header').getByTestId('found-by')).toHaveText(
		'found by MusicBrainz'
	);
});

// Scenario: Not enough to search
test('an Album with no Artist cannot be searched, and says why', async ({ page }) => {
	await mockAlbum(page, {
		album: { ...END_OF_DAY, artist: '', artistId: null },
		answer: () => null
	});
	await page.goto('/albums/album-1');

	const button = page.getByRole('button', { name: 'Search the net' });
	await expect(button).toBeDisabled();
	await expect(button).toHaveAccessibleDescription(/artist/);
});

// Scenario: Nothing found
test('an Album the sources do not know says so and stays as it is', async ({ page }) => {
	await mockAlbum(page, {
		answer: () => ({
			json: {
				tracksFound: 0,
				tracksAdded: 0,
				tunesAdded: 0,
				filled: [],
				sources: [],
				unreachable: []
			}
		})
	});
	await page.goto('/albums/album-1');
	await page.getByRole('button', { name: 'Search the net' }).click();

	await expect(page.getByRole('status').filter({ hasText: 'Nothing found' })).toBeVisible();
	await expect(page.getByTestId('no-audio')).toHaveCount(0);
});

// Scenario: A source unreachable
test('an unreachable source is named besides what was found', async ({ page }) => {
	await mockAlbum(page, {
		answer: () => ({ json: { ...SUMMARY, unreachable: ['thesession'] } })
	});
	await page.goto('/albums/album-1');
	await page.getByRole('button', { name: 'Search the net' }).click();

	await expect(page.getByRole('status').filter({ hasText: 'Found' })).toHaveText(
		'Found: 8 tracks, 6 tunes, release date. thesession.org could not be reached.'
	);
});

test('a search refused is told, and the button is back', async ({ page }) => {
	await mockAlbum(page, { answer: () => ({ status: 409 }) });
	await page.goto('/albums/album-1');
	await page.getByRole('button', { name: 'Search the net' }).click();

	await expect(page.getByRole('status').filter({ hasText: 'already running' })).toBeVisible();
	await expect(page.getByRole('button', { name: 'Search the net' })).toBeEnabled();
});

// Scenario: Anonymous visitor
test('an anonymous visitor is not offered "Search the net" on an Album', async ({ page }) => {
	await mockAlbum(page, { account: null, answer: () => null });
	await page.goto('/albums/album-1');

	await expect(page.getByRole('heading', { name: 'At the End of the Day' })).toBeVisible();
	await expect(page.getByRole('button', { name: /Search the net/ })).toHaveCount(0);
});

// Scenario: Search from the Album page, in the edit dialog
test('searching from the Album dialog fills the release date it left empty, not what was typed', async ({
	page
}) => {
	const state = await mockAlbum(page, {
		answer: (s) => {
			s.album = {
				...s.album,
				releaseDate: '1996-05-05',
				releaseDateSource: 'musicbrainz',
				coverUrl: '/api/albums/album-1/cover',
				coverSource: 'wikipedia',
				trackCount: 8,
				tracks: EIGHT
			};
			return { json: { ...SUMMARY, filled: ['releaseDate', 'cover'] } };
		}
	});
	await page.route('**/api/albums/album-1/cover', (route) =>
		route.fulfill({ status: 200, contentType: 'image/png', body: PNG })
	);
	await page.goto('/albums/album-1');
	await page.getByRole('button', { name: 'Edit album' }).click();
	const dialog = page.getByRole('dialog', { name: 'Edit album' });

	await dialog.getByLabel('Description').fill('Typed by alice');
	await dialog.getByRole('button', { name: 'Search the net' }).click();

	await expect(dialog.getByRole('status').filter({ hasText: 'Found' })).toContainText('8 tracks');
	expect(state.enriched).toBe(1);
	await expect(dialog.getByLabel('Release date')).toHaveValue('1996-05-05');
	await expect(dialog.getByTestId('found-by')).toHaveCount(2);
	await expect(dialog.getByLabel('Description')).toHaveValue('Typed by alice');
	await dialog.getByRole('tab', { name: /Tracks/ }).click();
	await expect(dialog.getByRole('tab', { name: 'Tracks (8)' })).toBeVisible();
});

// Scenario: While adding an album
test('"Add an album" searches the net once the Album exists, by default', async ({ page }) => {
	const order = [];
	await login(page);
	await page.route('**/api/me/favourites/ids', (route) => route.fulfill({ json: [] }));
	await page.route('**/api/tracks/comment-counts*', (route) => route.fulfill({ json: {} }));
	let found = false;
	await page.route('**/api/albums', (route) => {
		order.push('create');
		return route.fulfill({
			status: 201,
			json: { ...END_OF_DAY, id: 'wired', title: 'Wired', artist: 'Michael McGoldrick' }
		});
	});
	await page.route('**/api/albums/wired/enrich', (route) => {
		order.push('enrich');
		found = true;
		return route.fulfill({ json: SUMMARY });
	});
	await page.route('**/api/albums/wired/cover', (route) => route.fulfill({ status: 404 }));
	await page.route('**/api/albums/wired', (route) =>
		route.fulfill({
			json: {
				...END_OF_DAY,
				id: 'wired',
				title: 'Wired',
				artist: 'Michael McGoldrick',
				trackCount: found ? 8 : 0,
				tracks: found ? EIGHT : []
			}
		})
	);
	await page.goto('/albums/new');

	const choice = page.getByRole('checkbox', { name: /Search the net/ });
	await expect(choice).toBeChecked();
	await page.getByLabel('Title').fill('Wired');
	await page.getByLabel('Artist').fill('Michael McGoldrick');
	await page.getByRole('button', { name: 'Create' }).click();

	await expect(page).toHaveURL(/\/albums\/wired$/);
	await expect(page.getByTestId('no-audio')).toHaveCount(8);
	expect(order).toEqual(['create', 'enrich']);
});

test('"Add an album" does not search when the choice is turned off', async ({ page }) => {
	let enriched = false;
	await login(page);
	await page.route('**/api/albums', (route) =>
		route.fulfill({ status: 201, json: { ...END_OF_DAY, id: 'wired', title: 'Wired' } })
	);
	await page.route('**/api/albums/wired/enrich', (route) => {
		enriched = true;
		return route.fulfill({ json: SUMMARY });
	});
	await page.route('**/api/albums/wired', (route) =>
		route.fulfill({ json: { ...END_OF_DAY, id: 'wired', title: 'Wired' } })
	);
	await page.goto('/albums/new');
	await page.getByRole('checkbox', { name: /Search the net/ }).uncheck();
	await page.getByLabel('Title').fill('Wired');
	await page.getByLabel('Artist').fill('Michael McGoldrick');
	await page.getByRole('button', { name: 'Create' }).click();

	await expect(page).toHaveURL(/\/albums\/wired$/);
	expect(enriched).toBe(false);
});

// --- Artist -----------------------------------------------------------------------------------------------------

const ALTAN = {
	id: 'altan',
	name: 'Altan',
	kind: null,
	members: [],
	bands: [],
	instruments: [],
	origin: null,
	activeSince: null,
	bio: null,
	website: null,
	photoUrl: null,
	detailSources: {},
	trackCount: 0,
	albumCount: 0,
	tuneCount: 0,
	completeness: 0,
	topTunes: []
};

async function mockArtist(page, { artist = ALTAN, answer, account = ALICE } = {}) {
	const state = { artist, enriched: 0 };
	await login(page, account);
	await page.route('**/api/artists/*/albums', (route) => route.fulfill({ json: [] }));
	await page.route(/\/api\/artists\/[^/]+\/tracks(\?.*)?$/, (route) =>
		route.fulfill({ json: { items: [], nextCursor: null } })
	);
	await page.route('**/api/artists/altan/enrich', async (route) => {
		state.enriched++;
		const result = await answer(state, route);
		if (result) return route.fulfill(result);
	});
	await page.route(/\/api\/artists\/altan$/, (route) => route.fulfill({ json: state.artist }));
	return state;
}

const fills = (state, details, sources, unreachable = []) => {
	state.artist = { ...state.artist, ...details, detailSources: sources };
	return {
		json: {
			artist: state.artist,
			filled: Object.keys(sources).filter((k) => sources[k] !== 'declared'),
			unreachable
		}
	};
};

// Scenario: Fill the gaps
test('searching the net for an Artist marks the details found and leaves the others empty', async ({
	page
}) => {
	const slow = held();
	await mockArtist(page, {
		artist: { ...ALTAN, website: 'https://altan.example', detailSources: { website: 'declared' } },
		answer: async (state) => {
			await slow.gate;
			return fills(state, { origin: 'Donegal' }, { origin: 'musicbrainz', website: 'declared' });
		}
	});
	await page.goto('/artists/altan');
	await page.getByTestId('artist-header').getByRole('button', { name: 'Search the net' }).click();
	await expect(page.getByRole('button', { name: 'Searching the net…' })).toHaveAttribute(
		'aria-busy',
		'true'
	);
	slow.release();

	await expect(page.getByRole('status').filter({ hasText: 'Found' })).toHaveText('Found: origin.');
	const about = page.getByTestId('artist-about');
	await expect(about.getByTestId('about-origin')).toContainText('Donegal');
	await expect(about.getByTestId('about-origin').getByTestId('found-by')).toHaveText(
		'found by MusicBrainz'
	);
	await expect(about.getByRole('button', { name: '+ Add instruments' })).toBeVisible();
});

// Scenario: Declared details are kept
test('a declared detail is not marked as found', async ({ page }) => {
	await mockArtist(page, {
		artist: { ...ALTAN, origin: 'Belfast', detailSources: { origin: 'declared' } },
		answer: (state) => fills(state, {}, { origin: 'declared' })
	});
	await page.goto('/artists/altan');
	await page.getByTestId('artist-header').getByRole('button', { name: 'Search the net' }).click();

	const origin = page.getByTestId('about-origin');
	await expect(origin).toContainText('Belfast');
	await expect(origin.getByTestId('found-by')).toHaveCount(0);
});

// Scenario: Nothing found
test('an Artist the sources do not know says so', async ({ page }) => {
	await mockArtist(page, {
		answer: () => ({ json: { artist: ALTAN, filled: [], unreachable: ['musicbrainz'] } })
	});
	await page.goto('/artists/altan');
	await page.getByTestId('artist-header').getByRole('button', { name: 'Search the net' }).click();

	await expect(page.getByRole('status').filter({ hasText: 'Nothing found' })).toHaveText(
		'Nothing found. MusicBrainz could not be reached.'
	);
});

test('an anonymous visitor is not offered "Search the net" on an Artist', async ({ page }) => {
	await mockArtist(page, { account: null, answer: () => null });
	await page.goto('/artists/altan');

	await expect(page.getByRole('heading', { name: 'Altan' })).toBeVisible();
	await expect(page.getByRole('button', { name: /Search the net/ })).toHaveCount(0);
});

// Scenario: Search from the dialog
test('searching from the Artist dialog fills the empty fields and keeps what alice changed', async ({
	page
}) => {
	await mockArtist(page, {
		answer: (state) =>
			fills(
				state,
				{ kind: 'band', kindSource: 'musicbrainz', origin: 'Donegal', activeSince: 1987 },
				{ origin: 'musicbrainz', activeSince: 'musicbrainz' }
			)
	});
	await page.goto('/artists/altan');
	await page.getByRole('button', { name: 'Edit details' }).click();
	const dialog = page.getByRole('dialog', { name: 'Edit details' });

	await dialog.getByRole('spinbutton', { name: 'Active since' }).fill('1990');
	await dialog.getByRole('button', { name: 'Search the net' }).click();

	await expect(dialog.getByRole('status').filter({ hasText: 'Found' })).toBeVisible();
	await expect(dialog.getByRole('textbox', { name: 'Origin' })).toHaveValue('Donegal');
	await expect(dialog.getByRole('radio', { name: 'Band' })).toBeChecked();
	// alice's year stays, and carries no mark
	await expect(dialog.getByRole('spinbutton', { name: 'Active since' })).toHaveValue('1990');
	await expect(dialog.getByText('found by MusicBrainz')).toHaveCount(2);
	await expect(
		dialog.locator('label', { hasText: 'Active since' }).getByTestId('found-by')
	).toHaveCount(0);
});

// --- Bio credit -------------------------------------------------------------------------------------------------

// Scenario: Wikipedia extract
test('a bio from Wikipedia is credited with its licence and a link to the article', async ({
	page
}) => {
	await mockArtist(page, {
		artist: {
			...ALTAN,
			bio: 'Altan are an Irish band.',
			bioUrl: 'https://en.wikipedia.org/wiki/Altan_(band)',
			detailSources: { bio: 'wikipedia' }
		},
		answer: () => null
	});
	await page.goto('/artists/altan');

	const link = page.getByRole('link', { name: 'From Wikipedia (CC BY-SA)' });
	await expect(link).toHaveAttribute('href', 'https://en.wikipedia.org/wiki/Altan_(band)');
});

// Scenario: Generated
test('a generated bio is marked on a line below it, in text of at least 12 px', async ({
	page
}) => {
	await mockArtist(page, {
		artist: { ...ALTAN, bio: 'Altan is a band.', detailSources: { bio: 'generated' } },
		answer: () => null
	});
	await page.goto('/artists/altan');

	const mark = page.getByTestId('bio-mark');
	await expect(mark).toHaveText('Generated from the details');
	const size = await mark.evaluate((el) => parseFloat(getComputedStyle(el).fontSize));
	expect(size).toBeGreaterThanOrEqual(12);
	const [bio, line] = await Promise.all([
		page.getByText('Altan is a band.').boundingBox(),
		mark.boundingBox()
	]);
	expect(line.y).toBeGreaterThan(bio.y);
});

// Scenario: Edited
test('a bio alice rewrote carries no mark', async ({ page }) => {
	const state = await mockArtist(page, {
		artist: { ...ALTAN, bio: 'Altan is a band.', detailSources: { bio: 'generated' } },
		answer: () => null
	});
	await page.route('**/api/artists/altan/profile', (route) => {
		const body = route.request().postDataJSON();
		state.artist = { ...state.artist, ...body, detailSources: { bio: 'declared' } };
		return route.fulfill({ json: state.artist });
	});
	await page.goto('/artists/altan');
	await page.getByRole('button', { name: 'Edit details' }).click();
	const dialog = page.getByRole('dialog', { name: 'Edit details' });
	await expect(dialog.getByTestId('bio-mark')).toHaveText('Generated from the details');

	await dialog.getByRole('textbox', { name: 'Bio' }).fill('Founded in Donegal.');
	await expect(dialog.getByTestId('bio-mark')).toHaveCount(0);
	await dialog.getByRole('button', { name: 'Save' }).click();

	await expect(dialog).toBeHidden();
	await expect(page.getByText('Founded in Donegal.')).toBeVisible();
	await expect(page.getByTestId('bio-mark')).toHaveCount(0);
});

// --- Tune -------------------------------------------------------------------------------------------------------

const COOLEYS = {
	id: 'tune-1',
	name: "Cooley's",
	aliases: [],
	author: null,
	danceType: 'reel',
	key: null,
	sourceId: null,
	abc: null
};

async function mockTune(page, { answer, account = ALICE } = {}) {
	await login(page, account);
	await page.route('**/api/tunes/tune-1', (route) => route.fulfill({ json: COOLEYS }));
	await page.route('**/api/tunes/tune-1/comments', (route) => route.fulfill({ json: [] }));
	await page.route('**/api/tunes/tune-1/performances', (route) => route.fulfill({ json: [] }));
	await page.route('**/api/tunes/tune-1/albums', (route) => route.fulfill({ json: [] }));
	await page.route('**/api/tunes/tune-1/tracks*', (route) =>
		route.fulfill({ json: { items: [], nextCursor: null } })
	);
	await page.route('**/api/tunes/tune-1/enrich', (route) => route.fulfill(answer()));
}

// Scenario: Tune
test('searching the net for a Tune marks the author found with its source', async ({ page }) => {
	await mockTune(page, {
		answer: () => ({
			json: {
				tune: { ...COOLEYS, author: 'Paddy Fahey', key: 'E Dorian' },
				filled: ['author', 'key'],
				sources: { author: 'thesession', key: 'irishtune' },
				unreachable: []
			}
		})
	});
	await page.goto('/tunes/tune-1');
	await page.getByRole('button', { name: 'Search the net' }).click();

	await expect(page.getByRole('status').filter({ hasText: 'Found' })).toHaveText(
		'Found: author, key.'
	);
	const author = page.locator('dl > div').filter({ hasText: 'Author' });
	await expect(author).toContainText('Paddy Fahey');
	await expect(author.getByTestId('found-by')).toHaveText('found by thesession.org');
	const key = page.locator('dl > div').filter({ hasText: 'Key' });
	await expect(key.getByTestId('found-by')).toHaveText('found by irishtune.info');
});

// Scenario: Nothing found
test('a Tune the sources do not know says so', async ({ page }) => {
	await mockTune(page, {
		answer: () => ({ json: { tune: COOLEYS, filled: [], sources: {}, unreachable: [] } })
	});
	await page.goto('/tunes/tune-1');
	await page.getByRole('button', { name: 'Search the net' }).click();

	await expect(page.getByRole('status').filter({ hasText: 'Nothing found' })).toBeVisible();
});

// Scenario: Anonymous visitor
test('an anonymous visitor is not offered "Search the net" on a Tune', async ({ page }) => {
	await mockTune(page, { account: null, answer: () => ({ status: 401 }) });
	await page.goto('/tunes/tune-1');

	await expect(page.getByRole('heading', { name: "Cooley's" })).toBeVisible();
	await expect(page.getByRole('button', { name: /Search the net/ })).toHaveCount(0);
});

// --- Track ------------------------------------------------------------------------------------------------------

// Scenario: Track
test('searching the net from a Track expander is accepted, and the Album shows through the live update', async ({
	page
}) => {
	await fakeLiveStream(page);
	await login(page);
	const lonely = {
		id: 'track-1',
		title: 'Knees Up',
		artist: 'Dervish',
		album: null,
		format: 'MP3',
		tags: []
	};
	let current = lonely;
	let asked = 0;
	await page.route('**/api/tracks/*/waveform', (route) =>
		route.fulfill({ json: { status: 'FAILED', peaks: [] } })
	);
	await page.route('**/api/tracks/comment-counts*', (route) => route.fulfill({ json: {} }));
	await page.route('**/api/me/favourites/ids', (route) => route.fulfill({ json: [] }));
	await page.route('**/api/tracks/search*', (route) =>
		route.fulfill({ json: { items: [current], nextCursor: null } })
	);
	await page.route('**/api/tracks/track-1', (route) => route.fulfill({ json: current }));
	await page.route('**/api/tracks/track-1/enrich', (route) => {
		asked++;
		return route.fulfill({ status: 202 });
	});
	await page.goto('/tracks');

	await page.getByRole('button', { name: 'show track Knees Up detail button' }).click();
	await page.getByRole('button', { name: 'Search the net' }).click();
	await expect(page.getByRole('status').filter({ hasText: 'Searching the net' })).toBeVisible();
	expect(asked).toBe(1);

	current = { ...lonely, album: 'At the End of the Day', albumId: 'album-1' };
	await emit(page, 'track.indexed', 'track-1');
	await expect(page.getByTestId('track-album')).toHaveText('At the End of the Day');
});
