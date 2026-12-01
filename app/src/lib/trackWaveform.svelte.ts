import { live } from './live.svelte.js';
import TrackService, { type Waveform } from '../routes/tracks/Tracks.js';

/**
 * The waveform of one track at a time: fetched when the track is set, and fetched again when the server announces
 * that it was computed (`waveform.computed`) and when the live connection is back after a failure. Nothing polls.
 */
export class WaveformWatch {
	/** The latest answer for the watched track; null before it, and when the track has none. */
	waveform = $state.raw<Waveform | null>(null);
	readonly #service: TrackService;
	#trackId = '';
	/** The latest fetch: an answer to an earlier one, or for another track, must not replace a later one. */
	#latest = 0;

	constructor(service: TrackService = new TrackService()) {
		this.#service = service;
	}

	/** The peaks to draw: those of a `READY` waveform, else null. */
	get peaks(): number[] | null {
		return this.waveform?.status === 'READY' ? this.waveform.peaks : null;
	}

	/**
	 * Watches that track, until the returned function is called; meant for an `$effect`, which calls it when the
	 * track changes or the component goes away. An empty id watches nothing.
	 */
	watch(trackId: string): () => void {
		this.#trackId = trackId;
		this.waveform = null;
		if (!trackId) return () => {};
		this.#load();
		const stopComputed = live.on('waveform.computed', ({ id }) => {
			if (id === trackId) this.#load();
		});
		const stopReconnect = live.onReconnect(() => this.#load());
		return () => {
			stopComputed();
			stopReconnect();
			// A fetch still on its way is for a track nobody watches any more
			this.#latest++;
		};
	}

	#load() {
		const mine = ++this.#latest;
		const trackId = this.#trackId;
		void this.#service.findWaveform(trackId).then((waveform) => {
			if (mine === this.#latest && trackId === this.#trackId && waveform) this.waveform = waveform;
		});
	}
}
