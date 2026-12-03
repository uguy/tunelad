import { player } from './player.svelte.js';

/** Where the flute samples are served from (static/soundfonts/flute-mp3, one file per note), as abcjs wants it: with a trailing slash. */
const SOUNDFONT_URL = '/soundfonts/';
/** General MIDI program 73, the flute, the instrument of the soundfont. */
const FLUTE = 73;

export type Abcjs = typeof import('abcjs');
type Synth = InstanceType<Abcjs['synth']['CreateSynth']>;

/** abcjs is CommonJS: depending on the bundler, its API is the module, its default export, or the default's default. */
function resolveAbcjs(module: unknown): Abcjs {
	let candidate = module as Record<string, unknown>;
	for (let depth = 0; depth < 3 && typeof candidate.renderAbc !== 'function'; depth++) {
		candidate = candidate.default as Record<string, unknown>;
	}
	return candidate as unknown as Abcjs;
}

/** abcjs is large: it is fetched when first needed, and by no page that never shows a transcription. */
export function loadAbcjs(): Promise<Abcjs> {
	return import('abcjs').then(resolveAbcjs);
}

export interface PlayOptions {
	/** The tempo, as a percentage of the written one. */
	tempo?: number;
}

/**
 * The app's one ABC synth, shared by the sheet music viewer and the Tune and Set rows. It plays the transcriptions it is
 * given one after the other. Starting it pauses the audio player, and starting the audio player stops it: two sounds at
 * once help nobody. What plays is named by a `key`, so a control can tell whether it is its own sound.
 */
export class AbcPlayer {
	/** Who is playing, or being started, by the key it gave. */
	key = $state<string | null>(null);
	/** Whether the sound is still being made ready: the synth loads and primes before it is heard. */
	starting = $state(false);
	/** Whether the sound is heard. */
	playing = $state(false);
	/** Why the last start failed, and for whom. */
	failure = $state<{ key: string; message: string } | null>(null);

	#synth: Synth | undefined;
	#context: AudioContext | undefined;
	/** Incremented by every start and stop, so a start that was overtaken knows to give up. */
	#run = 0;

	isPlaying(key: string) {
		return this.key === key && this.playing;
	}

	isStarting(key: string) {
		return this.key === key && this.starting;
	}

	/**
	 * Plays the transcriptions in order, skipping the empty ones, replacing whatever plays. They may come as a promise, for
	 * a control that has to fetch them: the sound is still made inside the click. Says so when none is left to play.
	 */
	async play(
		key: string,
		abcs: (string | null | undefined)[] | Promise<(string | null | undefined)[]>,
		options: PlayOptions = {}
	) {
		this.stop();
		// Nothing to play, and nothing fetched: the audio player is left alone
		if (Array.isArray(abcs) && !abcs.some(Boolean)) return;
		const run = ++this.#run;
		this.key = key;
		this.failure = null;
		this.starting = true;
		// The audio context is made inside the click, as browsers only start audio on a user gesture
		const context = new AudioContext();
		this.#context = context;
		// Pausing is requested now, so the track stops as the click lands
		player.paused = true;
		try {
			const queue = (await abcs).filter((abc): abc is string => !!abc);
			if (run !== this.#run) return;
			if (!queue.length) {
				this.stop();
				this.failure = { key, message: 'None of these tunes has a transcription to play yet.' };
				return;
			}
			const abcjs = await loadAbcjs();
			if (!abcjs.synth.supportsAudio()) throw new Error('unsupported');
			for (let i = 0; i < queue.length; i++) {
				if (run !== this.#run) return;
				const last = i === queue.length - 1;
				const ended = await this.#start(abcjs, context, queue[i], options, run, last);
				if (!ended) return;
			}
		} catch {
			if (run !== this.#run) return;
			this.stop();
			this.failure = {
				key,
				message: 'This tune could not be played here. Check that your browser allows audio.'
			};
		}
	}

	/** Plays one transcription; resolves when it has ended, or false when it was overtaken. */
	async #start(
		abcjs: Abcjs,
		context: AudioContext,
		abc: string,
		options: PlayOptions,
		run: number,
		last: boolean
	): Promise<boolean> {
		const tune = abcjs.renderAbc(document.createElement('div'), abc)[0];
		const synth = new abcjs.synth.CreateSynth();
		this.#synth = synth;
		let ended!: () => void;
		const done = new Promise<void>((resolve) => (ended = resolve));
		await synth.init({
			visualObj: tune,
			audioContext: context,
			millisecondsPerMeasure: (tune.millisecondsPerMeasure() * 100) / (options.tempo ?? 100),
			options: { soundFontUrl: SOUNDFONT_URL, program: FLUTE, onEnded: () => ended() }
		});
		await synth.prime();
		if (run !== this.#run) return false;
		synth.start();
		this.starting = false;
		this.playing = true;
		await done;
		if (run !== this.#run) return false;
		if (last) this.stop();
		return true;
	}

	/** Stops the sound, whoever it is. */
	stop() {
		this.#run++;
		this.#synth?.stop();
		this.#synth = undefined;
		void this.#context?.close().catch(() => {});
		this.#context = undefined;
		this.starting = false;
		this.playing = false;
		this.key = null;
	}

	/** Stops the sound if it is that of `key`: a control going away silences its own sound only. */
	release(key: string) {
		if (this.key === key) this.stop();
	}
}

/** The app's ABC synth. */
export const abcPlayer = new AbcPlayer();

// Starting a track stops the tune
$effect.root(() => {
	$effect(() => {
		if (!player.paused && (abcPlayer.playing || abcPlayer.starting)) abcPlayer.stop();
	});
});
