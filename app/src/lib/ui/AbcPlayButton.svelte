<script lang="ts">
	import Icon from '../Icon.svelte';
	import { abcPlayer } from '../abcPlayer.svelte.js';

	interface Props {
		/** What the button plays, for its name: "Cooley's", or "the set Cooley's, The Kesh". */
		label: string;
		/** Names this sound in the app's one ABC player: the button shows what is its own. */
		soundKey: string;
		/** The transcriptions to play in order, as a promise when they must be fetched first. */
		abcs: () => (string | null | undefined)[] | Promise<(string | null | undefined)[]>;
		/** Why nothing can be played, when so: the button is disabled and says it. */
		unavailable?: string;
		/** A Compact row has a smaller target, as the Track rows do. */
		compact?: boolean;
	}

	let { label, soundKey, abcs, unavailable, compact = false }: Props = $props();

	const playing = $derived(abcPlayer.isPlaying(soundKey));
	const starting = $derived(abcPlayer.isStarting(soundKey));

	function click() {
		if (playing || starting) abcPlayer.stop();
		else void abcPlayer.play(soundKey, abcs());
	}
</script>

<button
	type="button"
	class="inline-flex shrink-0 items-center justify-center rounded-full bg-accent text-on-accent shadow-sm transition-colors hover:bg-accent-strong disabled:cursor-not-allowed disabled:opacity-50 {compact
		? 'h-9 w-9'
		: 'h-11 w-11'}"
	aria-label={unavailable
		? `Play ${label}, ${unavailable}`
		: `${playing || starting ? 'Stop' : 'Play'} ${label}`}
	aria-busy={starting}
	title={unavailable}
	disabled={!!unavailable}
	onclick={click}
>
	<Icon name={playing || starting ? 'pause' : 'play'} class={compact ? 'h-5 w-5' : 'h-6 w-6'} />
</button>
<span class="sr-only" role="status">{playing ? `Playing ${label}` : ''}</span>
