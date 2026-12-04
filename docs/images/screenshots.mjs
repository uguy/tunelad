// Retakes the UI screenshot of the README from the built frontend, with fixture data in place of the API.
//
//   cd app && bun run build && cd .. && node docs/images/screenshots.mjs
//
// It serves nothing itself: it starts `vite preview` (port 4173) when nothing listens there, mocks the REST API with
// page.route (alice logged in, a few tracks, favourites, playlists, waveforms) and writes docs/images/*.png. The data is fixed
// and the animations are off, so running it twice gives the same image.
import { spawn } from 'node:child_process';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { chromium } from '../../app/node_modules/@playwright/test/index.mjs';

const here = dirname(fileURLToPath(import.meta.url));
const BASE = 'http://localhost:4173';

const ALICE = { id: 'account-alice', displayName: 'Alice Liddell', admin: false };
const BOB = { id: 'account-bob', displayName: 'Bob Smith', admin: false };
const ALBUM = "Music at Matt Molloy's";
const track = (n, title, description, owner, tags = [], createdAt = null, durationSeconds = null) => ({
	id: `track-${n}`,
	title,
	description,
	artist: null,
	album: ALBUM,
	createdAt,
	durationSeconds,
	format: 'MP3',
	tags,
	owner
});
const TRACKS = [
	track(1, "Jackie Coleman's, Pigtown", `${ALBUM}, track 1`, ALICE, ['reel'], '2025-09-30T20:00:00Z', 252),
	track(2, "Over The Moor To Maggie, Fred Finn's, The Hunter's House", `${ALBUM}, track 3`, BOB, ['reel'], '2025-08-12T20:00:00Z', 331),
	track(3, 'Rocking The Cradle, The Twin', `${ALBUM}, track 6`, BOB, ['jig'], '2025-05-02T20:00:00Z', 208),
	track(4, 'Miss Monaghan, Maggie On The Shore', `${ALBUM}, track 9`, ALICE, ['reel'], '2025-03-20T20:00:00Z', 238),
	track(5, 'Kilkelly', `${ALBUM}, track 13`, BOB, ['song'], '2025-02-11T20:00:00Z', 260)
];
const FAVOURITES = [TRACKS[1], TRACKS[0], TRACKS[3]];
const summary = (id, name, description, tracks) => ({
	id,
	name,
	description,
	trackCount: tracks.length,
	updatedAt: '2026-11-27T10:00:00Z'
});
const SESSION = { id: 'p1', name: 'Saturday session', description: 'Set order for the pub', tracks: [TRACKS[2], TRACKS[0], TRACKS[1], TRACKS[3]] };
const SLOW = { id: 'p2', name: 'Late night', description: null, tracks: [TRACKS[4]] };
const PLAYLISTS = [SESSION, SLOW];
const PEAKS = Array.from({ length: 200 }, (_, i) =>
	Math.min(1, 0.25 + 0.55 * Math.abs(Math.sin(i / 7)) * (0.6 + 0.4 * Math.abs(Math.sin(i / 23))))
);

// Lists come a page at a time; the fixtures fit in one
const paged = (items) => ({ items, nextCursor: null });

async function mockApi(page) {
	const json = (route, body) => route.fulfill({ json: body });
	await page.route('**/api/me', (r) => json(r, ALICE));
	await page.route('**/api/me/favourites*', (r) => json(r, paged(FAVOURITES)));
	await page.route('**/api/me/favourites/ids', (r) => json(r, FAVOURITES.map((t) => t.id)));
	await page.route('**/api/tracks/search*', (r) => json(r, paged(TRACKS)));
	// A track's detail carries its Performances, one per tune named in its title
	await page.route('**/api/tracks/track-*', (r) => {
		const found = TRACKS.find((t) => r.request().url().endsWith(`/${t.id}`));
		if (!found) return r.fulfill({ status: 404 });
		const performances = found.title.split(', ').map((name, i) => ({
			position: i + 1,
			tuneId: `tune-${found.id}-${i + 1}`,
			tuneName: name,
			startOffsetSeconds: i * 120
		}));
		return json(r, { ...found, performances });
	});
	await page.route('**/api/tracks/*/comments', (r) => json(r, []));
	await page.route('**/api/tracks/*/waveform', (r) => json(r, { status: 'READY', peaks: PEAKS }));
	// The audio is not loaded: the player's clock then stays at zero, so that every run gives the same image
	await page.route('**/api/tracks/*/play', (r) => r.abort());
	await page.route('**/api/playlists*', (r) =>
		json(r, paged(PLAYLISTS.map((p) => summary(p.id, p.name, p.description, p.tracks))))
	);
	await page.route('**/api/playlists/*', (r) => {
		const found = PLAYLISTS.find((p) => r.request().url().endsWith(`/${p.id}`));
		return found
			? json(r, { ...summary(found.id, found.name, found.description, found.tracks), tracks: found.tracks })
			: r.fulfill({ status: 404 });
	});
	// No live stream: the pages are shown as they are after their first load
	await page.route('**/api/live', (r) => r.abort());
}

async function listening() {
	try {
		await fetch(BASE);
		return true;
	} catch {
		return false;
	}
}

const server = (await listening())
	? null
	: spawn('bun', ['run', 'preview'], { cwd: join(here, '../../app'), stdio: 'ignore' });
for (let i = 0; i < 60 && !(await listening()); i++) await new Promise((r) => setTimeout(r, 500));

const browser = await chromium.launch();
try {
	const shot = async (name, path, { scheme = 'light', ready, play } = {}) => {
		const context = await browser.newContext({
			viewport: { width: 1280, height: 800 },
			colorScheme: scheme,
			reducedMotion: 'reduce',
			serviceWorkers: 'block'
		});
		const page = await context.newPage();
		await mockApi(page);
		// The player shows "playing", but no sound is played: the clock stays at 0:00, so every run gives the same image
		await page.addInitScript(() => {
			HTMLMediaElement.prototype.play = () => Promise.resolve();
			// The audio request is aborted: keep the player from reporting that failure
			window.addEventListener('error', (e) => e.target instanceof HTMLMediaElement && e.stopImmediatePropagation(), true);
		});
		await page.goto(BASE + path);
		await page.getByTestId('track-title').first().waitFor().catch(() => {});
		await ready?.(page);
		if (play) await page.getByRole('button', { name: play }).click();
		// Everything is drawn: the fonts, the requests, and the waveform of each track
		await page.waitForLoadState('networkidle');
		await page.evaluate(() => document.fonts.ready);
		// Waveforms are fetched when their row nears the viewport: scroll through the list, then back to the top
		for (const row of await page.locator('[data-testid^=waveform]').all()) await row.scrollIntoViewIfNeeded();
		await page.evaluate(() => window.scrollTo(0, 0));
		await page.waitForFunction(
			() => document.querySelectorAll('[data-testid="waveform-placeholder"]').length === 0
		);
		await page.waitForTimeout(1000);
		await page.screenshot({ path: join(here, `${name}.png`) });
		await context.close();
		console.log(`docs/images/${name}.png`);
	};

	const play = "play track Jackie Coleman's, Pigtown button";
	await shot('track-list-dark', '/tracks', { scheme: 'dark', play });
} finally {
	await browser.close();
	server?.kill();
}
