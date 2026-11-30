import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { render } from 'vitest-browser-svelte';
import { page } from 'vitest/browser';
import { live } from '#lib/live.svelte.js';
import { FakeEventSource } from '#lib/live.testing.js';
import { player } from '#lib/player.svelte.js';
import type { Track, Waveform } from '../Tracks.js';
import TrackList from './TrackList.svelte';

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

const PENDING: Waveform = { status: 'PENDING', peaks: [] };
const READY: Waveform = {
	status: 'READY',
	peaks: Array.from({ length: 200 }, (_, i) => (i % 10) / 10)
};

/** The ids of the tracks whose waveform was asked for, in order, and what the server answers to the next ask. */
let asked: string[];
let answer: (id: string) => Promise<Waveform> | Waveform;
/** The tracks `GET /api/tracks/{id}` gives, by id; a track without an entry has no Performances. */
let wholes: Record<string, Track>;
/** The ids of the tracks fetched whole, in order. */
let detailAsks: string[];

beforeEach(() => {
	asked = [];
	wholes = {};
	detailAsks = [];
	answer = () => PENDING;
	FakeEventSource.instances = [];
	vi.stubGlobal('EventSource', FakeEventSource);
	vi.stubGlobal(
		'fetch',
		vi.fn(async (input: RequestInfo | URL) => {
			const path = new URL(String(input), 'http://localhost').pathname;
			// The comments of an opened track are not what these tests count
			if (path.endsWith('/comments')) return Response.json([]);
			if (path.endsWith('/comment-counts')) return Response.json({});
			const id = path.split('/')[3];
			// The track whole, fetched for the Tune preview: not a waveform ask
			if (path.split('/').length === 4) detailAsks.push(id);
			if (path.split('/').length === 4) return Response.json(wholes[id] ?? track(id, id));
			asked.push(id);
			return Response.json(await answer(id));
		})
	);
	live.open();
});

afterEach(() => {
	live.close();
	vi.restoreAllMocks();
	vi.unstubAllGlobals();
});

const source = () => FakeEventSource.instances[0];
const computed = (id: string) =>
	source().emit('waveform.computed', { type: 'waveform.computed', id });
const asks = (id: string) => asked.filter((asked) => asked === id).length;

describe('waveforms of the tracks list', () => {
	it('replaces the placeholder as soon as the server says the waveform is computed', async () => {
		const screen = await render(TrackList, { tracks: [track('track-1', 'Knees Up')] });
		await vi.waitFor(() => expect(asks('track-1')).toBe(1));
		await expect.element(page.getByTestId('waveform-placeholder')).toBeVisible();

		answer = () => READY;
		computed('track-1');

		await expect.element(page.getByTestId('waveform')).toBeVisible();
		expect(screen.container.querySelector('[data-testid="waveform-placeholder"]')).toBeNull();
		expect(asks('track-1')).toBe(2);
	});

	// The polling gave up after 30 seconds, so a waveform computed later (the startup backfill, say) never showed.
	// An event has no deadline, and nothing waits on a timer any more.
	it('does not poll: no timer asks again for a waveform that is still pending', async () => {
		const timers = vi.spyOn(globalThis, 'setTimeout');
		await render(TrackList, { tracks: [track('track-1', 'Knees Up')] });
		await vi.waitFor(() => expect(asks('track-1')).toBe(1));
		await new Promise((resolve) => setTimeout(resolve, 200));

		// The polling this replaces waited 3 seconds between attempts
		const polling = timers.mock.calls.filter(
			([, delay]) => typeof delay === 'number' && delay >= 3000
		);
		expect(polling).toHaveLength(0);
		expect(asks('track-1')).toBe(1);
	});

	it('does not fetch the waveform of a track that is not on screen, whatever the server says', async () => {
		const tracks = Array.from({ length: 40 }, (_, i) => track(`track-${i}`, `Tune ${i}`));
		await render(TrackList, { tracks });
		await vi.waitFor(() => expect(asks('track-0')).toBe(1));

		computed('track-39');
		await new Promise((resolve) => setTimeout(resolve, 200));

		expect(asks('track-39')).toBe(0);
	});

	it('ignores events without an id and for tracks it does not show', async () => {
		await render(TrackList, { tracks: [track('track-1', 'Knees Up')] });
		await vi.waitFor(() => expect(asks('track-1')).toBe(1));

		computed('track-unknown');
		source().emit('waveform.computed', { type: 'waveform.computed' });
		await new Promise((resolve) => setTimeout(resolve, 100));

		expect(asked).toEqual(['track-1']);
	});

	it('keeps the latest answer when an earlier one arrives after it', async () => {
		await render(TrackList, { tracks: [track('track-1', 'Knees Up')] });
		let late!: (waveform: Waveform) => void;
		answer = () => new Promise<Waveform>((resolve) => (late = resolve));
		// Rendering asked once already (answered at once, before `answer` changed): ask again, slowly
		await vi.waitFor(() => expect(asks('track-1')).toBe(1));
		computed('track-1');
		await vi.waitFor(() => expect(asks('track-1')).toBe(2));
		const slow = late;
		answer = () => READY;
		computed('track-1');
		await expect.element(page.getByTestId('waveform')).toBeVisible();

		// The slow answer, from before the waveform was computed, must not bring the placeholder back
		slow(PENDING);
		await new Promise((resolve) => setTimeout(resolve, 100));

		await expect.element(page.getByTestId('waveform')).toBeVisible();
	});

	it('asks again for the waveforms it showed when the connection is back after a failure', async () => {
		await render(TrackList, { tracks: [track('track-1', 'Knees Up')] });
		await vi.waitFor(() => expect(asks('track-1')).toBe(1));
		source().open();
		answer = () => READY;

		source().fail();
		source().open();

		await expect.element(page.getByTestId('waveform')).toBeVisible();
		expect(asks('track-1')).toBe(2);
	});

	it('stops listening when the list goes away', async () => {
		const screen = await render(TrackList, { tracks: [track('track-1', 'Knees Up')] });
		await vi.waitFor(() => expect(asks('track-1')).toBe(1));

		screen.unmount();
		computed('track-1');
		await new Promise((resolve) => setTimeout(resolve, 100));

		expect(asks('track-1')).toBe(1);
	});
});

describe('the details of a track without a set', () => {
	it('show the tunes once the track is indexed again with a set', async () => {
		let whole: Track = { ...track('track-1', 'Knees Up'), set: undefined, performances: [] };
		vi.stubGlobal(
			'fetch',
			vi.fn(async (input: RequestInfo | URL) => {
				const path = new URL(String(input), 'http://localhost').pathname;
				return path.endsWith('/waveform') ? Response.json(PENDING) : Response.json(whole);
			})
		);
		await render(TrackList, { tracks: [track('track-1', 'Knees Up')] });
		await page.getByRole('button', { name: 'show track Knees Up detail button' }).click();
		await expect.element(page.getByText('Knees Up, described').first()).toBeVisible();
		await expect.element(page.getByRole('heading', { name: 'Tunes' })).not.toBeInTheDocument();

		whole = {
			...whole,
			set: { id: 'set-1', tunes: [{ id: 'tune-1', name: "Cooley's", danceType: 'reel' }] },
			performances: [
				{
					position: 1,
					tuneId: 'tune-1',
					tuneName: "Cooley's",
					danceType: 'reel',
					startOffsetSeconds: 12,
					identification: 'identified'
				},
				{ position: 2, listedName: 'The Mystery Reel', startOffsetSeconds: 90 }
			]
		};
		source().emit('track.indexed', { type: 'track.indexed', id: 'track-1' });

		await expect.element(page.getByRole('heading', { name: 'Tunes' })).toBeVisible();
		await expect
			.element(page.getByRole('list', { name: 'tunes of Knees Up' }))
			.toHaveTextContent(
				"1. Cooley's reel starts at 0:12 Identified from the audio 2. The Mystery Reel (not in the catalogue) starts at 1:30"
			);
		await expect
			.element(page.getByRole('link', { name: "Cooley's" }))
			.toHaveAttribute('href', expect.stringMatching(/\/tunes\/tune-1$/));
		await expect
			.element(page.getByRole('link', { name: 'The Mystery Reel' }))
			.not.toBeInTheDocument();
		await expect.element(page.getByText('(not in the catalogue)')).toBeVisible();
	});
});

describe('the title block of a card', () => {
	const performances = (...names: (string | [string, boolean])[]): Track['performances'] =>
		names.map((name, i) =>
			typeof name === 'string'
				? { position: i + 1, tuneId: `tune-${i}`, tuneName: name, startOffsetSeconds: 0 }
				: { position: i + 1, listedName: name[0], startOffsetSeconds: 0 }
		);

	it('shows the title above the Owner, and larger and bolder', async () => {
		await render(TrackList, { tracks: [track('track-1', 'Knees Up')] });
		const title = page.getByTestId('track-title').element() as HTMLElement;
		const owner = page.getByTestId('track-owner').element() as HTMLElement;

		expect(title.compareDocumentPosition(owner) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
		const [titleStyle, ownerStyle] = [getComputedStyle(title), getComputedStyle(owner)];
		expect(parseFloat(titleStyle.fontSize)).toBeGreaterThan(parseFloat(ownerStyle.fontSize));
		expect(Number(titleStyle.fontWeight)).toBeGreaterThan(Number(ownerStyle.fontWeight));
	});

	it('gives the Owner, Artist, Album and number of Tunes on one meta line, then the Tune preview', async () => {
		wholes['track-1'] = {
			...track('track-1', 'Knees Up'),
			performances: performances("Cooley's", 'The Kesh')
		};
		await render(TrackList, {
			tracks: [{ ...track('track-1', 'Knees Up'), artist: 'Altan', album: 'Island Angel' }]
		});

		await expect
			.element(page.getByTestId('track-meta'))
			.toHaveTextContent('Bob Smith·Altan·Island Angel·2 tunes');
		await expect.element(page.getByTestId('track-tunes')).toHaveTextContent("Cooley's, The Kesh");
		await expect
			.element(page.getByTestId('track-tunes'))
			.toHaveAttribute('title', "Cooley's, The Kesh");
		expect(detailAsks).toEqual(['track-1']);
	});

	it('says "1 tune" for a single Performance, and leaves out a missing Artist and Album', async () => {
		wholes['track-1'] = { ...track('track-1', 'Knees Up'), performances: performances("Cooley's") };
		await render(TrackList, { tracks: [track('track-1', 'Knees Up')] });

		await expect.element(page.getByTestId('track-meta')).toHaveTextContent('Bob Smith·1 tune');
	});

	it('shows an unresolved Performance by its listed name', async () => {
		wholes['track-1'] = {
			...track('track-1', 'Knees Up'),
			performances: performances("Cooley's", ['Mystery Jig', false])
		};
		await render(TrackList, { tracks: [track('track-1', 'Knees Up')] });

		await expect
			.element(page.getByTestId('track-tunes'))
			.toHaveTextContent("Cooley's, Mystery Jig");
	});

	it('shows neither a Tune count nor a preview for a Track without Performances', async () => {
		await render(TrackList, { tracks: [track('track-1', 'Knees Up')] });
		await vi.waitFor(() => expect(detailAsks).toEqual(['track-1']));

		expect(page.getByTestId('track-meta').element().textContent?.trim()).toBe('Bob Smith');
		await expect.element(page.getByTestId('track-tunes')).not.toBeInTheDocument();
	});

	it('fetches a Track whole once, and not at all for a Catalogue Track', async () => {
		await render(TrackList, {
			tracks: [
				track('track-1', 'Knees Up'),
				{ ...track('track-2', 'Mossy Banks'), catalogue: true }
			]
		});
		await vi.waitFor(() => expect(detailAsks).toEqual(['track-1']));
		await page.getByRole('button', { name: 'show track Knees Up detail button' }).click();
		await new Promise((resolve) => setTimeout(resolve, 100));

		expect(detailAsks).toEqual(['track-1']);
	});
});

describe('the Performances of a card', () => {
	const KESH_NOTES = 'plays the B part twice';
	const withPerformances = (format = 'MP3'): Track => ({
		...track('track-1', 'Knees Up'),
		format,
		performances: [
			{
				position: 1,
				tuneId: 'tune-1',
				tuneName: "Cooley's",
				danceType: 'reel',
				startOffsetSeconds: 0,
				key: 'Em',
				identification: 'identified'
			},
			{
				position: 10,
				tuneId: 'tune-2',
				tuneName: 'The Kesh, also known as The Castle Jig of the Long Name',
				danceType: 'jig',
				startOffsetSeconds: 95.5,
				key: 'G',
				notes: KESH_NOTES,
				identification: 'identified'
			},
			{ position: 11, listedName: 'Mystery Jig', startOffsetSeconds: 200 }
		]
	});

	async function openTunes(format = 'MP3') {
		wholes['track-1'] = withPerformances(format);
		await render(TrackList, { tracks: [{ ...track('track-1', 'Knees Up'), format }] });
		await page.getByRole('button', { name: 'show track Knees Up detail button' }).click();
		await expect.element(page.getByRole('list', { name: 'tunes of Knees Up' })).toBeVisible();
		return page.getByTestId('performance');
	}

	afterEach(() => {
		player.source = null;
		player.paused = true;
	});

	it('separates the start offset from the key, with no glued punctuation', async () => {
		const rows = await openTunes();

		expect(rows.nth(1).element().textContent).toMatch(/starts at 1:35\.5\s+key G/);
		expect(rows.nth(1).element().textContent).not.toContain('·');
	});

	it('shows neither a key nor a badge when the Performance has none', async () => {
		const rows = await openTunes();

		expect(rows.nth(2).element().textContent).not.toContain('key');
		expect(rows.nth(2).element().querySelector('[data-identification]')).toBeNull();
	});

	it('plays the Track from the start offset of a Performance', async () => {
		await openTunes();

		await page
			.getByRole('button', {
				name: 'play The Kesh, also known as The Castle Jig of the Long Name from 1:35.5'
			})
			.click();

		expect(player.source).toEqual({ trackId: 'track-1', start: 95.5 });
		expect(player.paused).toBe(false);
	});

	it('shows the start offset as plain text while the Track cannot be played', async () => {
		const rows = await openTunes('WMA');

		expect(rows.nth(1).element().textContent).toContain('starts at 1:35.5');
		expect(
			rows.nth(1).element().querySelector('button[data-testid="performance-start"]')
		).toBeNull();
	});
});
