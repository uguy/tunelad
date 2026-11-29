import { expect, test } from '@playwright/test';

// UI-only tests for the live update requirements: the REST API is mocked with page.route, and the browser's
// EventSource is replaced by one the test drives, as there is no server behind these pages.
const ALICE = { id: 'account-alice', displayName: 'Alice Liddell', admin: false };

const track = (id, title, owner = 'Bob Smith') => ({
	id,
	title,
	description: `${title}, described`,
	artist: null,
	album: null,
	format: 'MP3',
	tags: [],
	owner: { id: `account-${owner.toLowerCase()}`, displayName: owner }
});
const KNEES_UP = track('track-1', 'Knees Up');
const MOSSY_BANKS = track('track-2', 'Mossy Banks');

const PEAKS = Array.from({ length: 200 }, (_, i) => (i % 10) / 10);

/**
 * Replaces EventSource with a fake that opens at once, and gives the test `window.__live` to send events, fail,
 * reconnect and count the connections the page opened.
 */
async function fakeLiveStream(page) {
	await page.addInitScript(() => {
		const sources = [];
		class FakeEventSource {
			constructor(url) {
				this.url = url;
				this.readyState = 0;
				this.listeners = {};
				sources.push(this);
				setTimeout(() => {
					this.readyState = 1;
					this.onopen?.();
				}, 0);
			}
			addEventListener(type, listener) {
				(this.listeners[type] ??= []).push(listener);
			}
			close() {
				this.closed = true;
				this.readyState = 2;
			}
		}
		window.EventSource = FakeEventSource;
		const current = () => sources.filter((source) => !source.closed).at(-1);
		window.__live = {
			opened: () => sources.length,
			emit: (type, id) =>
				current()?.listeners[type]?.forEach((listener) =>
					listener({ data: JSON.stringify({ type, id }) })
				),
			fail: () => {
				const source = current();
				source.readyState = 0;
				source.onerror?.();
			},
			reconnect: () => {
				const source = current();
				source.readyState = 1;
				source.onopen?.();
			}
		};
	});
}

const emit = (page, type, id) => page.evaluate(([t, i]) => window.__live.emit(t, i), [type, id]);

/**
 * Mocks who is logged in, the waveforms (`waveform.current` says what the server answers) and the search (`library`
 * holds what it finds), and opens the tracks page once its live connection is open.
 */
async function openTracks(page, { account = ALICE, tracks = [KNEES_UP, MOSSY_BANKS] } = {}) {
	const server = {
		library: tracks,
		waveform: { status: 'PENDING', peaks: [] },
		searches: [],
		waveformRequests: 0,
		commentCounts: {}
	};
	await fakeLiveStream(page);
	await page.route('**/api/me', (route) =>
		account ? route.fulfill({ json: account }) : route.fulfill({ status: 401 })
	);
	await page.route('**/api/tracks/*/waveform', (route) => {
		server.waveformRequests++;
		return route.fulfill({ json: server.waveform });
	});
	await page.route('**/api/tracks/comment-counts*', (route) =>
		route.fulfill({ json: server.commentCounts })
	);
	await page.route('**/api/tracks/search*', (route) => {
		server.searches.push(new URL(route.request().url()).searchParams.get('q'));
		return route.fulfill({ json: { items: server.library, nextCursor: null } });
	});
	await page.goto('/tracks');
	await expect(page.getByText(tracks[0].title)).toBeVisible();
	await page.waitForFunction(() => window.__live?.opened() === 1);
	return server;
}

test.describe('comment counts', () => {
	test('a count follows a comment posted elsewhere', async ({ page }) => {
		const server = await openTracks(page, { tracks: [KNEES_UP] });
		server.commentCounts = { [KNEES_UP.id]: 2 };
		await emit(page, 'comment.changed', KNEES_UP.id);
		await expect(page.getByRole('button', { name: 'Comments (2)' })).toBeVisible();

		server.commentCounts = { [KNEES_UP.id]: 3 };
		await emit(page, 'comment.changed', KNEES_UP.id);

		await expect(page.getByRole('button', { name: 'Comments (3)' })).toBeVisible();
	});
});

test.describe('waveforms', () => {
	test('a waveform appears without a reload once it is computed', async ({ page }) => {
		const server = await openTracks(page, { tracks: [KNEES_UP] });
		await expect(page.getByTestId('waveform-placeholder')).toBeVisible();
		await page.evaluate(() => (window.__notReloaded = true));

		server.waveform = { status: 'READY', peaks: PEAKS };
		await emit(page, 'waveform.computed', KNEES_UP.id);

		await expect(page.getByTestId('waveform')).toBeVisible();
		await expect(page.getByTestId('waveform-placeholder')).toHaveCount(0);
		expect(await page.evaluate(() => window.__notReloaded)).toBe(true);
	});

	test('a waveform computed long after the page was opened still appears', async ({ page }) => {
		const server = await openTracks(page, { tracks: [KNEES_UP] });
		// The polling this replaced gave up after 30 seconds; the placeholder just stays until the server says so
		await page.waitForTimeout(3500);
		expect(server.waveformRequests).toBe(1);

		server.waveform = { status: 'READY', peaks: PEAKS };
		await emit(page, 'waveform.computed', KNEES_UP.id);

		await expect(page.getByTestId('waveform')).toBeVisible();
	});

	test('a waveform that failed shows no waveform and no error', async ({ page }) => {
		const server = await openTracks(page, { tracks: [KNEES_UP] });

		server.waveform = { status: 'FAILED', peaks: [] };
		await emit(page, 'waveform.computed', KNEES_UP.id);

		await expect.poll(() => server.waveformRequests).toBe(2);
		await expect(page.getByTestId('waveform-placeholder')).toBeVisible();
	});
});

test.describe('the tracks list', () => {
	test("shows another user's new track", async ({ page }) => {
		const server = await openTracks(page);
		const hornpipe = track('track-3', 'Hornpipe Set', 'Carol');

		server.library = [hornpipe, KNEES_UP, MOSSY_BANKS];
		await emit(page, 'track.indexed', hornpipe.id);

		await expect(page.getByText('Hornpipe Set')).toBeVisible();
		await expect(page.getByText('Hornpipe Set')).toHaveCount(1);
	});

	test("shows another user's rename", async ({ page }) => {
		const server = await openTracks(page);

		server.library = [track('track-2', 'Mossy Banks (live)'), KNEES_UP];
		await emit(page, 'track.indexed', MOSSY_BANKS.id);

		await expect(page.getByText('Mossy Banks (live)')).toBeVisible();
		await expect(page.getByText('Mossy Banks', { exact: true })).toHaveCount(0);
	});

	test('drops a track another user deleted', async ({ page }) => {
		const server = await openTracks(page);

		server.library = [KNEES_UP];
		await emit(page, 'track.unindexed', MOSSY_BANKS.id);

		await expect(page.getByText('Mossy Banks')).toHaveCount(0);
		await expect(page.getByText('Knees Up')).toBeVisible();
	});

	test('an anonymous visitor sees it too', async ({ page }) => {
		const server = await openTracks(page, { account: null });
		const hornpipe = track('track-3', 'Hornpipe Set', 'Carol');

		server.library = [hornpipe, KNEES_UP, MOSSY_BANKS];
		await emit(page, 'track.indexed', hornpipe.id);

		await expect(page.getByText('Hornpipe Set')).toBeVisible();
	});

	test('a burst of events makes one request', async ({ page }) => {
		const server = await openTracks(page);
		server.searches.length = 0;

		for (let i = 0; i < 10; i++) await emit(page, 'track.indexed', `track-${i}`);

		await expect.poll(() => server.searches.length).toBe(1);
		await page.waitForTimeout(600);
		expect(server.searches).toEqual(['']);
	});

	test('refetches after the connection was lost and came back', async ({ page }) => {
		const server = await openTracks(page);
		const hornpipe = track('track-3', 'Hornpipe Set', 'Carol');

		await page.evaluate(() => window.__live.fail());
		server.library = [hornpipe, KNEES_UP, MOSSY_BANKS];
		await page.evaluate(() => window.__live.reconnect());

		await expect(page.getByText('Hornpipe Set')).toBeVisible();
	});

	test('keeps the list when the refetch fails', async ({ page }) => {
		await openTracks(page);
		await page.unroute('**/api/tracks/search*');
		await page.route('**/api/tracks/search*', (route) => route.fulfill({ status: 500 }));

		await emit(page, 'track.indexed', 'track-3');
		await page.waitForTimeout(600);

		await expect(page.getByText('Knees Up')).toBeVisible();
		await expect(page.getByText('Mossy Banks')).toBeVisible();
	});
});

test.describe('a set derived from the audio', () => {
	test('shows the tunes of an open track once it has a set', async ({ page }) => {
		let whole = { ...KNEES_UP, set: null, performances: [] };
		await page.route('**/api/tracks/track-1', (route) => route.fulfill({ json: whole }));
		await openTracks(page, { tracks: [KNEES_UP] });
		await page.getByRole('button', { name: 'show track Knees Up detail button' }).click();
		await expect(page.getByText('Knees Up, described').first()).toBeVisible();
		await expect(page.getByRole('list', { name: 'tunes of Knees Up' })).toHaveCount(0);

		whole = {
			...KNEES_UP,
			set: { id: 'set-1', tunes: [] },
			performances: [
				{
					position: 1,
					tuneId: 'tune-1',
					tuneName: "Cooley's",
					danceType: 'reel',
					startOffsetSeconds: 0,
					identification: 'identified'
				},
				{
					position: 2,
					tuneId: 'tune-2',
					tuneName: 'The Kesh',
					danceType: 'jig',
					startOffsetSeconds: 95,
					identification: 'identified'
				}
			]
		};
		const tunes = page.getByRole('list', { name: 'tunes of Knees Up' }).getByRole('listitem');
		// The event is ignored until the details have been fetched once, so it is sent again until it is taken in
		await expect(async () => {
			await emit(page, 'track.indexed', KNEES_UP.id);
			await expect(tunes).toHaveCount(2, { timeout: 500 });
		}).toPass();
		await expect(tunes.nth(0)).toContainText("Cooley's");
		await expect(tunes.nth(1)).toContainText('starts at 1:35');
	});
});

test.describe('the live connection', () => {
	test('is one per tab, however much the user navigates', async ({ page }) => {
		await openTracks(page);

		await page.getByRole('link', { name: 'Home', exact: true }).first().click();
		await expect(page).toHaveURL(/\/$/);
		await page.goBack();
		await expect(page.getByText('Knees Up')).toBeVisible();

		expect(await page.evaluate(() => window.__live.opened())).toBe(1);
	});
});

test.describe('favourites and playlists across tabs', () => {
	const summary = (id, name, trackCount) => ({
		id,
		name,
		description: null,
		trackCount,
		updatedAt: '2026-11-27T10:00:00Z'
	});

	/** Mocks alice's favourites and playlists, which the test changes, and opens the page with a live stream. */
	async function open(page, path) {
		const server = { favourites: [KNEES_UP], playlists: [summary('p1', 'Session tunes', 0)] };
		await fakeLiveStream(page);
		await page.route('**/api/me', (route) => route.fulfill({ json: ALICE }));
		await page.route('**/api/me/favourites*', (route) =>
			route.fulfill({ json: { items: server.favourites, nextCursor: null } })
		);
		await page.route('**/api/me/favourites/ids', (route) =>
			route.fulfill({ json: server.favourites.map((t) => t.id) })
		);
		await page.route('**/api/playlists', (route) =>
			route.fulfill({ json: { items: server.playlists, nextCursor: null } })
		);
		await page.route('**/api/playlists/p1', (route) =>
			route.fulfill({ json: { ...server.playlists[0], tracks: [] } })
		);
		await page.route('**/api/tracks/search*', (route) =>
			route.fulfill({ json: { items: [KNEES_UP, MOSSY_BANKS], nextCursor: null } })
		);
		await page.route('**/api/tracks/*/waveform', (route) =>
			route.fulfill({ json: { status: 'FAILED', peaks: [] } })
		);
		await page.goto(path);
		await page.waitForFunction(() => window.__live?.opened() === 1);
		return server;
	}

	test('a favourite added in another tab appears without a reload', async ({ page }) => {
		const server = await open(page, '/tracks/favourites');
		await expect(page.getByTestId('track-title')).toHaveText(['Knees Up']);
		await page.evaluate(() => (window.__notReloaded = true));

		server.favourites = [MOSSY_BANKS, KNEES_UP];
		await emit(page, 'favourite.changed', MOSSY_BANKS.id);

		await expect(page.getByTestId('track-title')).toHaveText(['Mossy Banks', 'Knees Up']);
		expect(await page.evaluate(() => window.__notReloaded)).toBe(true);
	});

	test('the heart of a track follows a favourite changed in another tab', async ({ page }) => {
		const server = await open(page, '/tracks');
		await expect(
			page.getByRole('button', { name: 'favourite track Mossy Banks button' })
		).toHaveAttribute('aria-pressed', 'false');

		server.favourites = [KNEES_UP, MOSSY_BANKS];
		await emit(page, 'favourite.changed', MOSSY_BANKS.id);

		await expect(
			page.getByRole('button', { name: 'favourite track Mossy Banks button' })
		).toHaveAttribute('aria-pressed', 'true');
	});

	test('the playlist list follows a playlist created in another tab', async ({ page }) => {
		const server = await open(page, '/tracks/playlists');
		await expect(page.getByRole('link', { name: /Session tunes/ })).toBeVisible();

		server.playlists = [summary('p2', 'Reels', 0), ...server.playlists];
		await emit(page, 'playlist.changed', 'p2');

		await expect(page.getByRole('link', { name: /Reels/ })).toBeVisible();
	});

	test('a playlist open in a tab follows its changes in another', async ({ page }) => {
		const server = await open(page, '/tracks/playlists/p1');
		await expect(page.getByRole('heading', { name: 'Session tunes' })).toBeVisible();

		server.playlists = [summary('p1', 'Renamed elsewhere', 0)];
		await emit(page, 'playlist.changed', 'p1');

		await expect(page.getByRole('heading', { name: 'Renamed elsewhere' })).toBeVisible();
	});

	test('the account counts follow the changes', async ({ page }) => {
		const server = await open(page, '/account');
		await expect(page.getByRole('link', { name: /1 favourite/ })).toBeVisible();

		server.favourites = [KNEES_UP, MOSSY_BANKS];
		await emit(page, 'favourite.changed', MOSSY_BANKS.id);

		await expect(page.getByRole('link', { name: /2 favourites/ })).toBeVisible();
	});

	test('everything is fetched again when the connection comes back', async ({ page }) => {
		const server = await open(page, '/tracks/favourites');
		await expect(page.getByTestId('track-title')).toHaveText(['Knees Up']);

		server.favourites = [MOSSY_BANKS];
		await page.evaluate(() => window.__live.fail());
		await page.evaluate(() => window.__live.reconnect());

		await expect(page.getByTestId('track-title')).toHaveText(['Mossy Banks']);
	});
});

test.describe('tunes, sets and performances', () => {
	const COOLEYS = { id: 'tune-1', name: "Cooley's", aliases: [], danceType: 'reel' };
	const KESH = { id: 'tune-2', name: 'The Kesh', aliases: [], danceType: 'jig' };
	const performance = (trackTitle) => ({
		trackId: 'track-1',
		trackTitle,
		artist: null,
		position: 1,
		startOffsetSeconds: 0,
		key: null,
		notes: null,
		abc: "X:1\nT:Cooley's\nK:Em\nEBBA B2 EB|"
	});

	/** Mocks the Tunes and Sets API from `server`, and opens the page once its live connection is open. */
	async function open(page, path, state = {}) {
		const server = {
			tunes: [COOLEYS],
			sets: [{ id: 'set-1', tunes: [COOLEYS] }],
			performances: [performance('Knees Up')],
			...state
		};
		await fakeLiveStream(page);
		await page.route('**/api/me', (route) => route.fulfill({ status: 401 }));
		await page.route('**/api/dance-types', (route) => route.fulfill({ json: ['jig', 'reel'] }));
		await page.route('**/api/tunes?*', (route) => {
			// pages of `pageSize` tunes, the cursor being the index of the first of the next
			const from = Number(new URL(route.request().url()).searchParams.get('after') ?? 0);
			const to = Math.min(from + (server.pageSize ?? Infinity), server.tunes.length);
			return route.fulfill({
				json: {
					items: server.tunes.slice(from, to),
					nextCursor: to < server.tunes.length ? String(to) : null
				}
			});
		});
		await page.route('**/api/tunes/*/performances', (route) =>
			route.fulfill({ json: server.performances })
		);
		await page.route('**/api/tunes/tune-1', (route) => route.fulfill({ json: COOLEYS }));
		await page.route('**/api/*/*/comments', (route) => route.fulfill({ json: [] }));
		await page.route('**/api/sets?*', (route) => {
			// pages of `setPageSize` sets, the cursor being the index of the first of the next
			const from = Number(new URL(route.request().url()).searchParams.get('after') ?? 0);
			const to = Math.min(from + (server.setPageSize ?? Infinity), server.sets.length);
			return route.fulfill({
				json: {
					items: server.sets.slice(from, to),
					nextCursor: to < server.sets.length ? String(to) : null
				}
			});
		});
		await page.route('**/api/sets/set-1', (route) => route.fulfill({ json: server.sets[0] }));
		await page.goto(path);
		await page.waitForFunction(() => window.__live?.opened() === 1);
		return server;
	}

	test('the tunes list shows a tune created elsewhere', async ({ page }) => {
		const server = await open(page, '/tunes');
		await expect(page.getByTestId('tune-name')).toHaveText(["Cooley's"]);

		server.tunes = [COOLEYS, KESH];
		await emit(page, 'tune.changed', KESH.id);

		await expect(page.getByTestId('tune-name')).toHaveText(["Cooley's", 'The Kesh']);
	});

	test('the tunes list fetches the loaded pages again and keeps the scroll position', async ({
		page
	}) => {
		const many = (n) =>
			Array.from({ length: n }, (_, i) => ({
				id: `tune-${i + 1}`,
				name: `Tune ${String(i + 1).padStart(3, '0')}`,
				aliases: [],
				danceType: 'jig'
			}));
		const server = await open(page, '/tunes', { tunes: many(60), pageSize: 30 });
		await page.getByRole('button', { name: 'Load more tunes' }).click();
		await expect(page.getByTestId('tune-name')).toHaveCount(60);
		const row = page.getByTestId('tune-name').nth(45);
		await row.scrollIntoViewIfNeeded();
		const before = await row.boundingBox();

		// a tune sorting first is created elsewhere: every loaded row moves down by one
		server.tunes = [{ id: 'tune-0', name: 'Tune 000', aliases: [], danceType: 'jig' }, ...many(60)];
		await emit(page, 'tune.changed', 'tune-0');

		// the same two pages are fetched again: the last tune moved on to the third
		await expect(page.getByTestId('tune-name').last()).toHaveText('Tune 059');
		await expect(page.getByTestId('tune-name')).toHaveCount(60);
		await expect(page.getByTestId('tune-name').first()).toHaveText('Tune 000');
		await expect(page.getByTestId('tune-name').nth(46)).toHaveText('Tune 046');
		const after = await page.getByTestId('tune-name').nth(46).boundingBox();
		expect(Math.abs(after.y - before.y)).toBeLessThan(2);
	});

	test('the sets list fetches the loaded pages again and keeps the scroll position', async ({
		page
	}) => {
		const many = (n) =>
			Array.from({ length: n }, (_, i) => ({
				id: `set-${i + 1}`,
				tunes: [{ ...COOLEYS, name: `Set ${String(i + 1).padStart(3, '0')}` }]
			}));
		const server = await open(page, '/sets', { sets: many(60), setPageSize: 30 });
		await page.getByRole('button', { name: 'Load more sets' }).click();
		await expect(page.getByTestId('set-tunes')).toHaveCount(60);
		const row = page.getByTestId('set-tunes').nth(45);
		await row.scrollIntoViewIfNeeded();
		const before = await row.boundingBox();

		// a set sorting first is created elsewhere: every loaded row moves down by one
		server.sets = [{ id: 'set-0', tunes: [{ ...COOLEYS, name: 'Set 000' }] }, ...many(60)];
		await emit(page, 'set.changed', 'set-0');

		await expect(page.getByTestId('set-tunes').first()).toContainText('Set 000');
		await expect(page.getByTestId('set-tunes')).toHaveCount(60);
		await expect(page.getByTestId('set-tunes').nth(46)).toContainText('Set 046');
		const after = await page.getByTestId('set-tunes').nth(46).boundingBox();
		expect(Math.abs(after.y - before.y)).toBeLessThan(2);
	});

	test('the tunes list shows tunes of a bulk import, announced without an id', async ({ page }) => {
		const server = await open(page, '/tunes');
		await expect(page.getByTestId('tune-name')).toHaveText(["Cooley's"]);

		server.tunes = [COOLEYS, KESH];
		await emit(page, 'tune.changed', undefined);

		await expect(page.getByTestId('tune-name')).toHaveText(["Cooley's", 'The Kesh']);
	});

	test('the tunes list is fetched again when the connection comes back', async ({ page }) => {
		const server = await open(page, '/tunes');
		await expect(page.getByTestId('tune-name')).toHaveText(["Cooley's"]);

		server.tunes = [COOLEYS, KESH];
		await page.evaluate(() => window.__live.fail());
		await page.evaluate(() => window.__live.reconnect());

		await expect(page.getByTestId('tune-name')).toHaveText(["Cooley's", 'The Kesh']);
	});

	test('the sets list shows a set created elsewhere', async ({ page }) => {
		const server = await open(page, '/sets');
		await expect(page.getByTestId('set-tunes')).toHaveCount(1);

		server.sets = [...server.sets, { id: 'set-2', tunes: [KESH] }];
		await emit(page, 'set.changed', 'set-2');

		await expect(page.getByTestId('set-tunes')).toHaveCount(2);
	});

	test('a tune page lists a performance added elsewhere', async ({ page }) => {
		const server = await open(page, '/tunes/tune-1');
		await expect(page.getByRole('heading', { name: /Knees Up/ })).toBeVisible();

		server.performances = [performance('Knees Up'), { ...performance('Mossy Banks'), position: 2 }];
		await emit(page, 'performance.changed', 'track-2');

		await expect(page.getByRole('heading', { name: /Mossy Banks/ })).toBeVisible();
		await expect(page.getByRole('heading', { name: /Knees Up/ })).toBeVisible();
	});
});

test.describe('the tracks list', () => {
	test('fetches the loaded pages again and keeps the scroll position', async ({ page }) => {
		const many = (n) =>
			Array.from({ length: n }, (_, i) =>
				track(`track-${i + 1}`, `Reel ${String(i + 1).padStart(3, '0')}`)
			);
		const server = { library: many(60) };
		await fakeLiveStream(page);
		await page.route('**/api/me', (route) => route.fulfill({ status: 401 }));
		await page.route('**/api/tracks/*/waveform', (route) =>
			route.fulfill({ json: { status: 'FAILED', peaks: [] } })
		);
		await page.route('**/api/tracks/search*', (route) => {
			// pages of 30 tracks, the cursor being the index of the first of the next
			const from = Number(new URL(route.request().url()).searchParams.get('after') ?? 0);
			const to = Math.min(from + 30, server.library.length);
			return route.fulfill({
				json: {
					items: server.library.slice(from, to),
					nextCursor: to < server.library.length ? String(to) : null
				}
			});
		});
		await page.goto('/tracks');
		await page.waitForFunction(() => window.__live?.opened() === 1);
		await page.getByRole('button', { name: 'Load more tracks' }).click();
		await expect(page.getByTestId('track-title')).toHaveCount(60);
		const row = page.getByTestId('track-title').nth(45);
		await row.scrollIntoViewIfNeeded();
		const before = await row.boundingBox();

		// a track is uploaded elsewhere and comes first: every loaded row moves down by one
		server.library = [track('track-0', 'Reel 000'), ...many(60)];
		await emit(page, 'track.indexed', 'track-0');

		await expect(page.getByTestId('track-title').first()).toHaveText('Reel 000');
		await expect(page.getByTestId('track-title')).toHaveCount(60);
		await expect(page.getByTestId('track-title').nth(46)).toHaveText('Reel 046');
		const after = await page.getByTestId('track-title').nth(46).boundingBox();
		expect(Math.abs(after.y - before.y)).toBeLessThan(2);
	});
});
