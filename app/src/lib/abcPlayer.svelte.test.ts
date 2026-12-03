import { beforeEach, describe, expect, it, vi } from 'vitest';
import { flushSync } from 'svelte';
import { player } from './player.svelte.js';
import { abcPlayer } from './abcPlayer.svelte.js';

const synths = vi.hoisted(() => ({
	created: [] as { abc: string; onEnded: () => void; start: () => void; stop: () => void }[],
	failPrime: false
}));

vi.mock('abcjs', () => ({
	default: {
		renderAbc: (_el: HTMLElement, abc: string) => [{ abc, millisecondsPerMeasure: () => 2000 }],
		synth: {
			supportsAudio: () => true,
			CreateSynth: class {
				#abc = '';
				#onEnded = () => {};
				start = vi.fn();
				stop = vi.fn();
				async init(args: { visualObj: { abc: string }; options: { onEnded: () => void } }) {
					this.#abc = args.visualObj.abc;
					this.#onEnded = args.options.onEnded;
				}
				async prime() {
					if (synths.failPrime) throw new Error('no soundfont');
					synths.created.push({
						abc: this.#abc,
						onEnded: this.#onEnded,
						start: this.start,
						stop: this.stop
					});
				}
			}
		}
	}
}));

class FakeAudioContext {
	close = vi.fn(async () => {});
}

/** Waits for the n-th synth to be primed and started: abcjs is imported, then the synth loads and primes, asynchronously. */
const synthsStarted = (n: number) =>
	vi.waitFor(() => {
		const synth = synths.created[n - 1];
		if (!synth || !vi.mocked(synth.start).mock.calls.length)
			throw new Error(`synth ${n} not started`);
	});

beforeEach(() => {
	abcPlayer.stop();
	synths.created.length = 0;
	synths.failPrime = false;
	player.paused = true;
	vi.stubGlobal('AudioContext', FakeAudioContext);
});

describe('abcPlayer, one sound at a time', () => {
	it('pauses the audio player when a tune starts', async () => {
		player.paused = false;

		void abcPlayer.play('tune:1', ['X:1\nK:D\nA|']);
		await synthsStarted(1);

		expect(player.paused).toBe(true);
		expect(abcPlayer.isPlaying('tune:1')).toBe(true);
		expect(synths.created[0].start).toHaveBeenCalled();
	});

	it('stops when the audio player starts', async () => {
		void abcPlayer.play('tune:1', ['X:1\nK:D\nA|']);
		await synthsStarted(1);
		expect(abcPlayer.playing).toBe(true);

		player.paused = false;
		flushSync();

		expect(abcPlayer.playing).toBe(false);
		expect(abcPlayer.key).toBeNull();
		expect(synths.created[0].stop).toHaveBeenCalled();
	});

	it('replaces the sound of another control', async () => {
		void abcPlayer.play('tune:1', ['X:1\nK:D\nA|']);
		await synthsStarted(1);
		void abcPlayer.play('tune:2', ['X:2\nK:D\nB|']);
		await synthsStarted(2);

		expect(synths.created[0].stop).toHaveBeenCalled();
		expect(abcPlayer.isPlaying('tune:1')).toBe(false);
		expect(abcPlayer.isPlaying('tune:2')).toBe(true);
	});

	it('plays the transcriptions in order, skipping the empty ones', async () => {
		void abcPlayer.play('set:1', ['X:1\nT:Cooleys', null, 'X:3\nT:Kesh']);
		await synthsStarted(1);
		expect(synths.created.map((s) => s.abc)).toEqual(['X:1\nT:Cooleys']);

		synths.created[0].onEnded();
		await synthsStarted(2);
		expect(synths.created.map((s) => s.abc)).toEqual(['X:1\nT:Cooleys', 'X:3\nT:Kesh']);
		expect(abcPlayer.isPlaying('set:1')).toBe(true);

		synths.created[1].onEnded();
		await vi.waitFor(() => expect(abcPlayer.playing).toBe(false));
		expect(abcPlayer.playing).toBe(false);
	});

	it('plays nothing, and leaves the audio player alone, when nothing has a transcription', async () => {
		player.paused = false;

		await abcPlayer.play('set:1', [null, undefined, '']);

		expect(player.paused).toBe(false);
		expect(abcPlayer.key).toBeNull();
	});

	it('says who could not start', async () => {
		synths.failPrime = true;

		await abcPlayer.play('tune:1', ['X:1\nK:D\nA|']);

		expect(abcPlayer.failure?.key).toBe('tune:1');
		expect(abcPlayer.playing).toBe(false);
	});

	it('is stopped by release for its own key only', async () => {
		void abcPlayer.play('tune:1', ['X:1\nK:D\nA|']);
		await synthsStarted(1);

		abcPlayer.release('tune:2');
		expect(abcPlayer.playing).toBe(true);
		abcPlayer.release('tune:1');
		expect(abcPlayer.playing).toBe(false);
	});
});
