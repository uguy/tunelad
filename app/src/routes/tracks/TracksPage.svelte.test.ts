import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { render } from 'vitest-browser-svelte';
import { page } from 'vitest/browser';
import { live } from '#lib/live.svelte.js';
import { trackSearch } from '#lib/trackSearch.svelte.js';
import { FakeEventSource } from '#lib/live.testing.js';
import TracksPage from './+page.svelte';
import type { Track } from './Tracks.js';

// The page reads the SvelteKit page state (the track just uploaded, the deep link) and resolves its links
const pageState = vi.hoisted(() => ({
	url: new URL('http://localhost/tracks'),
	state: {} as { uploaded?: unknown }
}));
vi.mock('$app/state', () => ({ page: pageState }));
vi.mock('$app/paths', () => ({ resolve: (path: string) => path }));

const track = (id: string, title: string): Track => ({
	id,
	title,
	description: `${title}, described`,
	artist: null,
	album: null,
	format: 'MP3',
	tags: [],
	owner: { id: 'account-bob', displayName: 'Bob Smith' }
});
const KNEES_UP = track('track-1', 'Knees Up');
const MOSSY_BANKS = track('track-2', 'Mossy Banks');
const RAIN = track('track-3', 'Rain on tin');

/** The searches the page made, and what the server answers to the next ones, by search text. */
let searches: string[];
let answers: Record<string, Track[] | 'error'>;
/** How many tracks the server puts in a page; the cursor it hands out is the offset of the next one. */
let pageSize: number;
/** The cursors the page sent, `null` for a first page. */
let cursors: (string | null)[];
/** The review queue requests the page made, and what the server answers to them. */
let reviews: (string | null)[];
let reviewQueue: Track[];

beforeEach(() => {
	pageState.state = {};
	trackSearch.text = '';
	trackSearch.submitted = '';
	trackSearch.submissions = 0;
	searches = [];
	cursors = [];
	reviews = [];
	reviewQueue = [];
	pageSize = 50;
	answers = { '': [KNEES_UP, MOSSY_BANKS] };
	FakeEventSource.instances = [];
	vi.stubGlobal('EventSource', FakeEventSource);
	vi.stubGlobal(
		'fetch',
		vi.fn(async (input: RequestInfo | URL) => {
			const url = new URL(String(input), 'http://localhost');
			if (url.pathname === '/api/tracks/search') {
				const text = url.searchParams.get('q') ?? '';
				searches.push(text);
				const after = url.searchParams.get('after');
				cursors.push(after);
				const answer = answers[text] ?? [];
				if (answer === 'error') return new Response(null, { status: 500 });
				const from = after ? Number(after) : 0;
				const items = answer.slice(from, from + pageSize);
				const next = from + pageSize;
				return Response.json({ items, nextCursor: next < answer.length ? String(next) : null });
			}
			if (url.pathname === '/api/tracks' && url.searchParams.get('review') === 'true') {
				reviews.push(url.searchParams.get('after'));
				return Response.json({ items: reviewQueue, nextCursor: null });
			}
			// Waveforms are not under test here
			return Response.json({ status: 'FAILED', peaks: [] });
		})
	);
	live.open();
});

afterEach(() => {
	live.close();
	vi.unstubAllGlobals();
});

const source = () => FakeEventSource.instances[0];
const indexed = (id: string) => source().emit('track.indexed', { type: 'track.indexed', id });
const unindexed = (id: string) => source().emit('track.unindexed', { type: 'track.unindexed', id });

async function showTracks() {
	const screen = await render(TracksPage);
	await expect.element(page.getByText('Knees Up')).toBeVisible();
	// the first page was read to show it: only the searches that follow are counted
	searches.length = 0;
	return screen;
}

/** Searches for the text, the way the header's search field does. */
async function search(text: string) {
	trackSearch.text = text;
	trackSearch.submit();
	await vi.waitFor(() => expect(searches).toContain(text));
}

describe('the tracks list and live updates', () => {
	it('shows a track another user uploaded, once it is searchable, and shows it once', async () => {
		await showTracks();
		answers[''] = [RAIN, KNEES_UP, MOSSY_BANKS];

		indexed(RAIN.id);

		await expect.element(page.getByText('Rain on tin')).toBeVisible();
		expect(page.getByText('Rain on tin').elements()).toHaveLength(1);
		expect(page.getByText('Knees Up').elements()).toHaveLength(1);
	});

	it('shows a track the visitor just uploaded once, when the live update for it arrives', async () => {
		// The upload page hands the new track over, on top of the list, until search lists it
		pageState.state = { uploaded: RAIN };
		await render(TracksPage);
		await expect.element(page.getByText('Rain on tin')).toBeVisible();
		await expect.element(page.getByText('Knees Up')).toBeVisible();
		searches.length = 0;
		answers[''] = [RAIN, KNEES_UP, MOSSY_BANKS];

		indexed(RAIN.id);
		await vi.waitFor(() => expect(searches).toHaveLength(1));
		await new Promise((resolve) => setTimeout(resolve, 100));

		await expect.element(page.getByText('Rain on tin')).toBeVisible();
		expect(page.getByText('Rain on tin').elements()).toHaveLength(1);
	});

	it('keeps the track the visitor just uploaded when a refetch does not list it yet', async () => {
		pageState.state = { uploaded: RAIN };
		await render(TracksPage);
		await expect.element(page.getByText('Rain on tin')).toBeVisible();
		await expect.element(page.getByText('Knees Up')).toBeVisible();
		searches.length = 0;

		// Another user's change arrives before search has caught up with the upload
		indexed('track-9');
		await vi.waitFor(() => expect(searches).toHaveLength(1));
		await new Promise((resolve) => setTimeout(resolve, 100));

		expect(page.getByText('Rain on tin').elements()).toHaveLength(1);
	});

	it('shows the new title of a track another user edited', async () => {
		await showTracks();
		answers[''] = [track('track-1', 'Knees Up (live)'), MOSSY_BANKS];

		indexed(KNEES_UP.id);

		await expect.element(page.getByText('Knees Up (live)')).toBeVisible();
		expect(page.getByText('Knees Up', { exact: true }).elements()).toHaveLength(0);
	});

	it('drops a track another user deleted', async () => {
		await showTracks();
		answers[''] = [MOSSY_BANKS];

		unindexed(KNEES_UP.id);

		await expect.element(page.getByText('Mossy Banks')).toBeVisible();
		await vi.waitFor(() => expect(page.getByText('Knees Up').elements()).toHaveLength(0));
	});

	it('makes one request for a burst of events', async () => {
		await showTracks();

		for (let i = 0; i < 10; i++) indexed(`track-${i}`);
		await vi.waitFor(() => expect(searches).toHaveLength(1));
		await new Promise((resolve) => setTimeout(resolve, 600));

		expect(searches).toEqual(['']);
	});

	it('refetches with the search text of the results shown', async () => {
		await showTracks();
		answers['rain'] = [RAIN];
		await search('rain');
		await expect.element(page.getByText('Rain on tin')).toBeVisible();
		searches.length = 0;
		answers['rain'] = [RAIN, track('track-4', 'Rain again')];

		indexed('track-4');

		await expect.element(page.getByText('Rain again')).toBeVisible();
		expect(searches).toEqual(['rain']);
	});

	it('does not use text that was typed and not searched', async () => {
		await showTracks();
		answers['rain'] = [RAIN];
		await search('rain');
		trackSearch.text = 'sun';
		searches.length = 0;
		answers['rain'] = [RAIN, track('track-4', 'Rain again')];

		indexed('track-4');

		await expect.element(page.getByText('Rain again')).toBeVisible();
		expect(searches).toEqual(['rain']);
		expect(trackSearch.text).toBe('sun');
	});

	it('keeps the list when the refetch fails', async () => {
		await showTracks();
		answers[''] = 'error';

		indexed(RAIN.id);
		await vi.waitFor(() => expect(searches).toHaveLength(1));
		await new Promise((resolve) => setTimeout(resolve, 100));

		await expect.element(page.getByText('Knees Up')).toBeVisible();
		await expect.element(page.getByText('Mossy Banks')).toBeVisible();
	});

	it('refetches when the connection is back after a failure', async () => {
		await showTracks();
		source().open();
		answers[''] = [RAIN, KNEES_UP, MOSSY_BANKS];

		source().fail();
		source().open();

		await expect.element(page.getByText('Rain on tin')).toBeVisible();
	});
});

describe('the tracks list loads a page at a time', () => {
	/** Pages load on scroll, or by the Load more button: this reads them all the way a visitor would. */
	async function loadEverything(lastTitle: string) {
		await vi.waitFor(
			async () => {
				const more = page.getByRole('button', { name: /Load more tracks/ });
				if (more.elements().length > 0) await more.click({ timeout: 1000 });
				expect(page.getByText(lastTitle).elements()).toHaveLength(1);
			},
			{ timeout: 5000 }
		);
	}
	const many = Array.from({ length: 5 }, (_, i) => track(`track-${i + 10}`, `Reel ${i + 1}`));

	it('follows the cursor to the last page', async () => {
		answers[''] = many;
		pageSize = 2;

		await render(TracksPage);
		await loadEverything('Reel 5');

		expect(page.getByRole('button', { name: /Load more tracks/ }).elements()).toHaveLength(0);
		expect(cursors).toEqual([null, '2', '4']);
	});

	it('starts again from the first page on a new query', async () => {
		answers[''] = many;
		answers['rain'] = [RAIN];
		pageSize = 2;
		await render(TracksPage);
		await loadEverything('Reel 5');
		cursors.length = 0;

		await search('rain');

		await expect.element(page.getByText('Rain on tin')).toBeVisible();
		expect(page.getByText('Reel 1').elements()).toHaveLength(0);
		expect(cursors).toEqual([null]);
	});

	it('reloads the pages already loaded on a live update', async () => {
		answers[''] = many;
		pageSize = 2;
		await render(TracksPage);
		await loadEverything('Reel 5');
		cursors.length = 0;
		answers[''] = [track('track-10', 'Reel 1 (live)'), ...many.slice(1)];

		indexed('track-10');

		await expect.element(page.getByText('Reel 1 (live)')).toBeVisible();
		expect(page.getByText('Reel 5').elements()).toHaveLength(1);
		expect(cursors).toEqual([null, '2', '4']);
	});
});

describe('the review queue', () => {
	it('swaps the list for the tracks to review, each saying what it lacks, and back', async () => {
		reviewQueue = [
			{ ...RAIN, albumId: null, set: { id: 'set-1', tunes: [] } as never },
			{ ...MOSSY_BANKS, albumId: 'album-1', set: null }
		];
		await showTracks();
		const toggle = page.getByRole('button', { name: 'To review' });
		await expect.element(toggle).toHaveAttribute('aria-pressed', 'false');

		await toggle.click();

		await expect.element(toggle).toHaveAttribute('aria-pressed', 'true');
		await expect.element(page.getByText('Rain on tin')).toBeVisible();
		expect(page.getByText('Knees Up').elements()).toHaveLength(0);
		await expect.element(page.getByText('No album', { exact: true })).toBeVisible();
		await expect.element(page.getByText('No set', { exact: true })).toBeVisible();

		await toggle.click();

		await expect.element(toggle).toHaveAttribute('aria-pressed', 'false');
		await expect.element(page.getByText('Knees Up')).toBeVisible();
		expect(page.getByText('No album').elements()).toHaveLength(0);
	});

	it('says nothing needs review when the queue is empty', async () => {
		await showTracks();

		await page.getByRole('button', { name: 'To review' }).click();

		await expect.element(page.getByText('Nothing to review')).toBeVisible();
	});

	it('reads the queue again on a live update', async () => {
		await showTracks();
		await page.getByRole('button', { name: 'To review' }).click();
		await expect.element(page.getByText('Nothing to review')).toBeVisible();
		reviewQueue = [{ ...RAIN, albumId: null }];

		indexed(RAIN.id);

		await expect.element(page.getByText('Rain on tin')).toBeVisible();
	});
});
