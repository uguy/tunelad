import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { render } from 'vitest-browser-svelte';
import { page } from 'vitest/browser';
import { live } from '#lib/live.svelte.js';
import { FakeEventSource } from '#lib/live.testing.js';
import { player } from '#lib/player.svelte.js';
import { viewMode } from '#lib/viewMode.svelte.js';
import type { Track } from '../Tracks.js';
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

/** The other paths asked for, which a row should not need: a waveform, say. */
let asked: string[];
/** The tracks `GET /api/tracks/{id}` gives, by id; a track without an entry has no Performances. */
let wholes: Record<string, Track>;
/** The ids of the tracks fetched whole, in order. */
let detailAsks: string[];

beforeEach(() => {
	asked = [];
	wholes = {};
	detailAsks = [];
	viewMode.set('list');
	viewMode.wide = true;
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
			asked.push(path);
			return Response.json({});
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

describe('the rows of the tracks list', () => {
	it('shows no waveform and asks for none', async () => {
		const screen = await render(TrackList, { tracks: [track('track-1', 'Knees Up')] });
		await vi.waitFor(() => expect(detailAsks).toEqual(['track-1']));

		expect(screen.container.querySelector('[data-testid^="waveform"]')).toBeNull();
		expect(asked).toEqual([]);
	});

	it('asks for the Tunes of the tracks near the viewport only', async () => {
		const tracks = Array.from({ length: 40 }, (_, i) => track(`track-${i}`, `Tune ${i}`));
		await render(TrackList, { tracks });
		await vi.waitFor(() => expect(detailAsks).toContain('track-0'));

		expect(detailAsks).not.toContain('track-39');
	});

	it('stops listening when the list goes away', async () => {
		const screen = await render(TrackList, { tracks: [track('track-1', 'Knees Up')] });
		await vi.waitFor(() => expect(detailAsks).toEqual(['track-1']));
		await page.getByRole('button', { name: 'show track Knees Up detail button' }).click();

		screen.unmount();
		source().emit('track.indexed', { type: 'track.indexed', id: 'track-1' });
		await new Promise((resolve) => setTimeout(resolve, 100));

		expect(detailAsks).toEqual(['track-1']);
	});
});

describe('the details of a track without a set', () => {
	it('show the tunes once the track is indexed again with a set', async () => {
		let whole: Track = { ...track('track-1', 'Knees Up'), set: undefined, performances: [] };
		vi.stubGlobal(
			'fetch',
			vi.fn(async (input: RequestInfo | URL) => {
				const path = new URL(String(input), 'http://localhost').pathname;
				return path.endsWith('/comment-counts') ? Response.json({}) : Response.json(whole);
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

describe('the row of a track', () => {
	const performances = (...names: (string | [string, boolean])[]): Track['performances'] =>
		names.map((name, i) =>
			typeof name === 'string'
				? { position: i + 1, tuneId: `tune-${i}`, tuneName: name, startOffsetSeconds: 0 }
				: { position: i + 1, listedName: name[0], startOffsetSeconds: 0 }
		);
	const withDance = (names: [string, string][]): Track['performances'] =>
		names.map(([name, danceType], i) => ({
			position: i + 1,
			tuneId: `tune-${i}`,
			tuneName: name,
			danceType,
			startOffsetSeconds: 0
		}));

	it('shows the title above the Artist, and larger and bolder', async () => {
		await render(TrackList, {
			tracks: [{ ...track('track-1', 'Knees Up'), artist: 'Altan' }]
		});
		const title = page.getByTestId('track-title').element() as HTMLElement;
		const artist = page.getByTestId('track-artist').element() as HTMLElement;

		expect(title.compareDocumentPosition(artist) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
		const [titleStyle, artistStyle] = [getComputedStyle(title), getComputedStyle(artist)];
		expect(parseFloat(titleStyle.fontSize)).toBeGreaterThan(parseFloat(artistStyle.fontSize));
		expect(Number(titleStyle.fontWeight)).toBeGreaterThan(Number(artistStyle.fontWeight));
	});

	it('gives the Artist, then the Dance types and the first Tune names on the second line', async () => {
		wholes['track-1'] = {
			...track('track-1', 'Knees Up'),
			performances: withDance([
				["Cooley's", 'reel'],
				['The Kesh', 'jig'],
				["Morrison's", 'jig']
			])
		};
		await render(TrackList, { tracks: [{ ...track('track-1', 'Knees Up'), artist: 'Altan' }] });

		await expect
			.element(page.getByTestId('track-meta'))
			.toHaveTextContent("Altan·reel · jig·Cooley's, The Kesh +1");
		await expect
			.element(page.getByTestId('track-tunes'))
			.toHaveAttribute('title', "Cooley's, The Kesh, Morrison's");
		expect(detailAsks).toEqual(['track-1']);
	});

	it('truncates the second line rather than wrapping it', async () => {
		wholes['track-1'] = {
			...track('track-1', 'Knees Up'),
			performances: performances("Cooley's", 'The Kesh')
		};
		await render(TrackList, { tracks: [{ ...track('track-1', 'Knees Up'), artist: 'Altan' }] });

		const line = page.getByTestId('track-meta');
		await expect.element(line).toHaveTextContent("Altan·Cooley's, The Kesh");
		// The look is Tailwind's, which the unit tests do not load: the end-to-end tests check the layout
		await expect.element(line).toHaveClass('truncate');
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

	it('leaves out an empty second line, and shows a dash for a missing Album', async () => {
		await render(TrackList, { tracks: [track('track-1', 'Knees Up')] });
		await vi.waitFor(() => expect(detailAsks).toEqual(['track-1']));

		await expect.element(page.getByTestId('track-meta')).not.toBeInTheDocument();
		await expect.element(page.getByTestId('track-tunes')).not.toBeInTheDocument();
		expect(page.getByTestId('track-album').element().textContent?.trim()).toBe('—');
	});

	it('names every icon-only control by its action and the track', async () => {
		await render(TrackList, { tracks: [track('track-1', 'Drowsy Maggie')] });

		// The heart, plus and menu of a logged-in visitor are tested with the page in the end-to-end tests: here nobody is
		await expect
			.element(page.getByRole('button', { name: 'show track Drowsy Maggie detail button' }))
			.toBeVisible();
		await expect
			.element(page.getByRole('button', { name: 'play track Drowsy Maggie button' }))
			.toBeVisible();
	});

	it('shows no checkbox to a visitor who is not logged in, or without a selection', async () => {
		await render(TrackList, { tracks: [track('track-1', 'Knees Up')] });

		await expect.element(page.getByRole('checkbox')).not.toBeInTheDocument();
	});

	it('shows the Tunes in a Tunes column in the Compact view', async () => {
		viewMode.set('compact');
		viewMode.wide = true;
		wholes['track-1'] = {
			...track('track-1', 'Knees Up'),
			performances: performances("Cooley's", ['Mystery Jig', false])
		};
		await render(TrackList, { tracks: [track('track-1', 'Knees Up')] });

		await expect
			.element(page.getByTestId('track-tunes-column'))
			.toHaveTextContent("Cooley's · Mystery Jig");
		await expect.element(page.getByTestId('track-artwork')).not.toBeInTheDocument();
	});

	it('shows the Added and Time columns when the tracks have them', async () => {
		const added = new Date(Date.now() - 2 * 86400_000).toISOString();
		await render(TrackList, {
			tracks: [{ ...track('track-1', 'Knees Up'), createdAt: added, durationSeconds: 252 }]
		});

		await expect.element(page.getByTestId('track-added')).toHaveTextContent('2 days ago');
		await expect.element(page.getByTestId('track-time')).toHaveTextContent('4:12');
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

	it('shows the Owner, tags and description only in the expander', async () => {
		await render(TrackList, {
			tracks: [{ ...track('track-1', 'Knees Up'), tags: ['reel'] }]
		});
		await expect.element(page.getByTestId('track-owner')).not.toBeInTheDocument();
		await expect.element(page.getByText('#reel')).not.toBeInTheDocument();

		await page.getByRole('button', { name: 'show track Knees Up detail button' }).click();

		await expect.element(page.getByTestId('track-owner')).toHaveTextContent('Owner: Bob Smith');
		await expect.element(page.getByText('#reel')).toBeVisible();
	});

	it('marks the loaded track and turns its play button into a pause button', async () => {
		await render(TrackList, { tracks: [track('track-1', 'Knees Up')] });
		await page.getByRole('button', { name: 'play track Knees Up button' }).click();

		await expect
			.element(page.getByRole('button', { name: 'pause track Knees Up button' }))
			.toBeVisible();
		expect(document.querySelector('[data-loaded]')).not.toBeNull();
		player.source = null;
		player.paused = true;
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
				name: 'Play The Kesh, also known as The Castle Jig of the Long Name from 1:35.5'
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
