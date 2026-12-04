<script lang="ts">
	import { resolve } from '$app/paths';
	import Icon from './Icon.svelte';
	import FavouriteButton from './FavouriteButton.svelte';
	import { formatTime } from './artwork.js';
	import { player, type MediaSource } from './player.svelte.js';
	import { live } from './live.svelte.js';
	import { refreshOnLive } from './liveRefresh.js';
	import { seekValueText, type Start } from './seekKeys.js';
	import { WaveformWatch } from './trackWaveform.svelte.js';
	import Waveform from './Waveform.svelte';
	import TrackService, { type Track } from '../routes/tracks/Tracks.js';
	import { tuneName } from '../routes/tracks/rows.js';

	/** The outcome of the last copy, for the source it was made on: a new source drops it. */
	type CopyResult = { source: MediaSource } & (
		{ status: 'copied' } | { status: 'failed'; fallbackLink: string }
	);
	// raw: kept by reference, so that it can be compared with the current source
	let lastCopy = $state.raw<CopyResult | null>(null);
	const copy = $derived(lastCopy?.source === player.source ? lastCopy : null);

	// A media fragment (#t=) makes the browser start at that time, fetching the matching byte range.
	const src = $derived(
		player.source
			? `/api/tracks/${player.source.trackId}/play` +
					(player.source.start > 0 ? `#t=${player.source.start}` : '')
			: ''
	);

	/** The source the browser could not load, such as audio the server is still converting. */
	let failedSource = $state.raw<MediaSource | null>(null);
	const unplayable = $derived(player.source !== null && failedSource === player.source);

	const title = $derived(player.source ? (player.track?.title ?? 'Loading…') : 'Nothing playing');
	const owner = $derived(player.track?.owner?.displayName);
	const artist = $derived(player.track?.artist);
	const artistId = $derived(player.track?.artistId);
	const trackId = $derived(player.source?.trackId ?? '');

	const trackService = new TrackService();
	const waveformWatch = new WaveformWatch(trackService);
	// Only the loaded track's waveform is fetched, and again when the server says it was computed
	$effect(() => waveformWatch.watch(trackId));

	/** The loaded track whole, with its Performances: the queue's tracks come from searches, which have none. */
	let detail = $state.raw<Track | null>(null);
	let detailRequest = 0;
	function loadDetail(id: string) {
		const mine = ++detailRequest;
		void trackService.findOne(id).then((found) => {
			if (mine === detailRequest && found) detail = found;
		});
	}
	$effect(() => {
		const id = trackId;
		detail = null;
		if (!id) return;
		loadDetail(id);
		const stop = refreshOnLive(live, ['track.indexed'], () => loadDetail(id));
		return () => {
			stop();
			detailRequest++;
		};
	});

	const starts = $derived<Start[]>(
		(detail?.id === trackId ? (detail.performances ?? []) : []).map((p) => ({
			seconds: p.startOffsetSeconds,
			name: tuneName(p)
		}))
	);
	const duration = $derived(
		player.duration > 0
			? player.duration
			: (player.track?.durationSeconds ??
					(detail?.id === trackId ? detail.durationSeconds : 0) ??
					0)
	);

	async function copyLinkAtCurrentTime() {
		if (!player.source) return;
		const copiedSource = player.source;
		const link = new URL(
			`${resolve('/tracks')}?play=${encodeURIComponent(copiedSource.trackId)}&t=${Math.floor(player.currentTime)}`,
			location.origin
		).href;
		try {
			await navigator.clipboard.writeText(link);
			lastCopy = { source: copiedSource, status: 'copied' };
		} catch {
			// No clipboard (insecure context or permission denied): show the link to copy by hand.
			lastCopy = { source: copiedSource, status: 'failed', fallbackLink: link };
		}
	}

	const iconButton =
		'inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-full text-ink max-sm:relative max-sm:after:absolute max-sm:after:-inset-1 max-sm:after:content-[""] transition-colors hover:text-accent-ink disabled:opacity-30 disabled:hover:text-ink';
</script>

<!-- The app's one audio element: the controls below drive it through the player state -->
<audio
	id="player"
	{src}
	preload="none"
	autoplay
	bind:currentTime={player.currentTime}
	bind:paused={player.paused}
	bind:volume={player.volume}
	bind:muted={player.muted}
	onloadedmetadata={(e) => player.metadataLoaded(e.currentTarget.duration)}
	onended={() => player.ended()}
	onerror={() => {
		if (player.source) failedSource = player.source;
	}}
></audio>

<section
	aria-label="player"
	class="fixed inset-x-0 bottom-0 z-40 border-t border-line bg-surface/95 shadow-[0_-2px_12px_rgb(0_0_0/0.12)] backdrop-blur"
>
	<!-- On phones, the progress is a thin line along the top edge, in place of the waveform -->
	<div class="h-0.5 bg-line sm:hidden" aria-hidden="true" data-testid="phone-progress">
		<div
			class="h-full bg-accent"
			style:width="{player.progressOf(player.source?.trackId ?? '') * 100}%"
		></div>
	</div>

	<div class="mx-auto flex h-16 max-w-6xl items-center gap-2 px-3 sm:gap-4 sm:px-6 lg:px-8">
		<div class="flex items-center gap-1">
			<button
				type="button"
				class={iconButton}
				aria-label="Previous track"
				disabled={!player.hasPrevious}
				onclick={() => player.previous()}
			>
				<Icon name="previous" />
			</button>
			<button
				type="button"
				class="inline-flex h-10 w-10 shrink-0 items-center justify-center rounded-full bg-accent text-on-accent max-sm:relative max-sm:after:absolute max-sm:after:-inset-0.5 max-sm:after:content-[''] transition-colors hover:bg-accent-strong disabled:opacity-40"
				aria-label={player.paused ? 'Play' : 'Pause'}
				disabled={!player.source}
				onclick={() => player.toggle()}
			>
				<Icon name={player.paused ? 'play' : 'pause'} class="h-5 w-5" />
			</button>
			<button
				type="button"
				class={iconButton}
				aria-label="Next track"
				disabled={!player.hasNext}
				onclick={() => player.next()}
			>
				<Icon name="next" />
			</button>
		</div>

		<div class="hidden min-w-0 flex-1 items-center gap-3 sm:flex">
			<span class="w-12 text-right text-xs tabular-nums text-accent-ink" data-testid="elapsed">
				{formatTime(player.currentTime)}
			</span>
			<div class="min-w-0 flex-1">
				{#if player.source}
					<Waveform
						compact
						peaks={waveformWatch.peaks}
						label={title}
						name="Seek"
						valuetext={seekValueText(player.currentTime, duration, starts)}
						progress={duration > 0 ? player.currentTime / duration : 0}
						{duration}
						starts={starts.map((s) => s.seconds)}
						onseek={(fraction) => player.seek(fraction * duration)}
					/>
				{:else}
					<!-- Nothing to seek in: a flat line where the waveform will be -->
					<div class="h-px bg-line" aria-hidden="true"></div>
				{/if}
			</div>
			<span class="w-12 text-xs tabular-nums text-ink-muted" data-testid="duration">
				{formatTime(duration)}
			</span>
		</div>

		<div class="group hidden items-center md:flex">
			<button
				type="button"
				class={iconButton}
				aria-label={player.muted ? 'Unmute' : 'Mute'}
				onclick={() => player.toggleMute()}
			>
				<Icon name={player.muted || player.volume === 0 ? 'muted' : 'volume'} />
			</button>
			<input
				type="range"
				aria-label="volume"
				class="h-1 w-20 cursor-pointer accent-accent"
				min="0"
				max="1"
				step="0.01"
				value={player.muted ? 0 : player.volume}
				oninput={(e) => player.setVolume(Number(e.currentTarget.value))}
			/>
		</div>

		<div class="flex min-w-0 flex-1 items-center gap-3 sm:w-64 sm:flex-none">
			{#if trackId}
				<!-- The title's link opens the same page: a second stop for the same target would only be noise -->
				<a
					href={resolve('/tracks/[id]', { id: trackId })}
					tabindex="-1"
					aria-hidden="true"
					data-testid="player-artwork"
					class="block h-10 w-10 shrink-0 rounded-sm bg-nested"
				></a>
			{/if}
			<div class="min-w-0 leading-tight">
				{#if owner}
					<p class="truncate text-xs text-ink-muted" data-testid="player-owner">{owner}</p>
				{/if}
				<p class="truncate text-sm font-medium" data-testid="player-title">
					{#if trackId}
						<a
							href={resolve('/tracks/[id]', { id: trackId })}
							class="rounded-sm hover:underline focus-visible:outline-2 focus-visible:outline-accent"
						>
							{title}
						</a>
					{:else}
						{title}
					{/if}
				</p>
				{#if artist}
					<p class="truncate text-xs text-ink-muted" data-testid="player-artist">
						{#if artistId}
							<a
								href={resolve(`/artists/${encodeURIComponent(artistId)}` as '/')}
								class="rounded-sm hover:text-ink hover:underline focus-visible:outline-2 focus-visible:outline-accent"
							>
								{artist}
							</a>
						{:else}
							{artist}
						{/if}
					</p>
				{/if}
				{#if unplayable}
					<p role="status" class="truncate text-xs text-danger" data-testid="player-unplayable">
						This audio cannot be played yet.
					</p>
				{/if}
			</div>
		</div>

		<div class="flex items-center gap-1">
			{#if player.source}
				<FavouriteButton trackId={player.source.trackId} {title} />
			{/if}
			<button
				id="copy-link-at-current-time-btn"
				type="button"
				class={iconButton}
				aria-label="Copy link at current time"
				title="Copy link at current time"
				disabled={!player.source}
				onclick={copyLinkAtCurrentTime}
			>
				<Icon name="link" />
			</button>
			{#if copy?.status === 'copied'}
				<span role="status" class="text-xs whitespace-nowrap text-ink-muted">Link copied</span>
			{/if}
		</div>
	</div>

	{#if copy?.status === 'failed'}
		<div class="mx-auto max-w-6xl px-3 pb-2 sm:px-6 lg:px-8">
			<input
				aria-label="link at current time"
				class="w-full rounded border-line bg-surface px-2 py-1 text-sm text-ink"
				readonly
				value={copy.fallbackLink}
				onfocus={(e) => e.currentTarget.select()}
			/>
		</div>
	{/if}
</section>
