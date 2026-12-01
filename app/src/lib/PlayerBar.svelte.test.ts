import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { render } from 'vitest-browser-svelte';
import { page } from 'vitest/browser';
import PlayerBar from './PlayerBar.svelte';
import { player } from './player.svelte.js';

const KNEES_UP = {
	id: 'track-1',
	title: 'Knees Up',
	artist: 'Dervish',
	format: 'MP3',
	durationSeconds: 252,
	performances: [
		{ position: 1, tuneId: 't1', tuneName: 'Drowsy Maggie', startOffsetSeconds: 0 },
		{ position: 2, tuneId: 't2', tuneName: 'The Rakes of Kildare', startOffsetSeconds: 124 }
	]
};
const PEAKS = Array.from({ length: 100 }, (_, i) => (i % 10) / 10);

/** Answers the API calls of the bar: the track whole and its waveform. */
function stubApi(waveform: unknown = { status: 'READY', peaks: PEAKS }) {
	vi.stubGlobal(
		'fetch',
		vi.fn(async (url: string) => {
			const json = (body: unknown) => new Response(JSON.stringify(body));
			if (url.endsWith('/waveform')) return json(waveform);
			if (url.startsWith('/api/tracks/')) return json(KNEES_UP);
			return new Response(null, { status: 404 });
		})
	);
}

beforeEach(() => {
	stubApi();
	// A test page has had no click: the browser would refuse the autoplay the bound `paused` asks for
	vi.spyOn(HTMLMediaElement.prototype, 'play').mockResolvedValue();
	player.source = null;
	player.track = null;
});

afterEach(() => {
	vi.restoreAllMocks();
	vi.unstubAllGlobals();
	player.source = null;
	player.track = null;
});

describe('PlayerBar', () => {
	it('says in text when the loaded audio cannot be played yet', async () => {
		const screen = await render(PlayerBar);
		player.play('track-1', 0, { id: 'track-1', title: 'Touching Cloth' });
		await expect.element(page.getByTestId('player-title')).toHaveTextContent('Touching Cloth');
		expect(screen.container.querySelector('[data-testid="player-unplayable"]')).toBeNull();

		// What the browser does when the server answers 503 while the audio is being converted
		document.querySelector('audio')!.dispatchEvent(new Event('error'));

		await expect
			.element(page.getByRole('status').filter({ hasText: 'This audio cannot be played yet' }))
			.toBeVisible();
	});

	it('forgets the message when another track is loaded', async () => {
		const screen = await render(PlayerBar);
		player.play('track-1', 0, { id: 'track-1', title: 'Touching Cloth' });
		await expect.element(page.getByTestId('player-title')).toBeVisible();
		document.querySelector('audio')!.dispatchEvent(new Event('error'));
		await expect.element(page.getByTestId('player-unplayable')).toBeVisible();

		player.play('track-2', 0, { id: 'track-2', title: 'Knees Up' });

		await expect.element(page.getByTestId('player-title')).toHaveTextContent('Knees Up');
		expect(screen.container.querySelector('[data-testid="player-unplayable"]')).toBeNull();
	});

	it('shows the loaded track as a slider named Seek, with its value spoken', async () => {
		stubApi();
		await render(PlayerBar);
		player.play('track-1', 0, { id: 'track-1', title: 'Knees Up' });
		player.duration = 252;
		player.currentTime = 84;

		const slider = page.getByRole('slider', { name: 'Seek' });
		await expect
			.element(slider)
			.toHaveAttribute('aria-valuetext', '1:24 of 4:12, tune 1 Drowsy Maggie');
		await expect.element(page.getByTestId('waveform')).toBeVisible();
		await expect.element(page.getByTestId('elapsed')).toHaveTextContent('1:24');
		await expect.element(page.getByTestId('duration')).toHaveTextContent('4:12');
		expect(document.querySelectorAll('[data-testid="tick"]')).toHaveLength(2);
	});

	it('takes the duration from the track until the audio has loaded', async () => {
		stubApi();
		await render(PlayerBar);
		player.play('track-1', 0, { id: 'track-1', title: 'Knees Up', durationSeconds: 252 });

		await expect.element(page.getByTestId('duration')).toHaveTextContent('4:12');
	});

	it('jumps to the next Tune with PageDown and moves five seconds with the arrow', async () => {
		stubApi();
		await render(PlayerBar);
		player.play('track-1', 0, { id: 'track-1', title: 'Knees Up' });
		player.duration = 252;
		player.currentTime = 84;
		const slider = page.getByRole('slider', { name: 'Seek' });
		await expect.element(page.getByTestId('tick').first()).toBeInTheDocument();

		slider
			.element()
			.dispatchEvent(new KeyboardEvent('keydown', { key: 'PageDown', bubbles: true }));
		expect(player.currentTime).toBe(124);

		slider
			.element()
			.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowRight', bubbles: true }));
		expect(player.currentTime).toBe(129);
	});

	it('shows a thin progress line while the waveform is pending, still a slider', async () => {
		stubApi({ status: 'PENDING', peaks: [] });
		await render(PlayerBar);
		player.play('track-1', 0, { id: 'track-1', title: 'Knees Up' });

		await expect.element(page.getByTestId('waveform-placeholder')).toBeVisible();
		await expect.element(page.getByRole('slider', { name: 'Seek' })).toBeVisible();
	});

	it('links the title to the Track page', async () => {
		stubApi();
		await render(PlayerBar);
		player.play('track-1', 0, { id: 'track-1', title: 'Knees Up' });

		await expect
			.element(page.getByRole('link', { name: 'Knees Up' }))
			.toHaveAttribute('href', '/tracks/track-1');
	});

	it('links the Artist name to the Artist page when its id is known, else shows it as text', async () => {
		stubApi();
		await render(PlayerBar);
		player.play('track-1', 0, {
			id: 'track-1',
			title: 'Knees Up',
			artist: 'Dervish',
			artistId: 'artist-1'
		});
		await expect
			.element(page.getByRole('link', { name: 'Dervish' }))
			.toHaveAttribute('href', '/artists/artist-1');

		player.play('track-2', 0, { id: 'track-2', title: 'Reel', artist: 'Altan' });
		await expect.element(page.getByTestId('player-artist')).toHaveTextContent('Altan');
		expect(document.querySelector('[data-testid="player-artist"] a')).toBeNull();
	});
});
