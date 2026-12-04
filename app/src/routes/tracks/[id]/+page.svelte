<script lang="ts">
	import { page } from '$app/state';
	import { resolve } from '$app/paths';
	import { onMount } from 'svelte';
	import AbcViewer from '#lib/AbcViewer.svelte';
	import AddToPlaylist from '#lib/AddToPlaylist.svelte';
	import Comments from '#lib/Comments.svelte';
	import FavouriteButton from '#lib/FavouriteButton.svelte';
	import Icon from '#lib/Icon.svelte';
	import Waveform from '#lib/Waveform.svelte';
	import { artworkInitials, formatTime } from '#lib/artwork.js';
	import { live } from '#lib/live.svelte.js';
	import { refreshOnLive } from '#lib/liveRefresh.js';
	import { formatOffset } from '#lib/offset.js';
	import { player, type PlayerTrack } from '#lib/player.svelte.js';
	import { seekValueText } from '#lib/seekKeys.js';
	import { WaveformWatch } from '#lib/trackWaveform.svelte.js';
	import IdentificationBadge from '../IdentificationBadge.svelte';
	import { formatDuration, tuneName } from '../rows.js';
	import { setTitle } from '../../sets/Sets.js';
	import TrackService, { CONVERTED_FORMATS, type Audio, type Track } from '../Tracks.js';

	const service = new TrackService();
	const waveformWatch = new WaveformWatch(service);
	const id = $derived(page.params.id ?? '');

	let track = $state.raw<Track | null>(null);
	let status = $state<'loading' | 'ready' | 'notfound' | 'error'>('loading');
	let audio = $state<Audio['status'] | undefined>();
	let sheetOpen = $state(false);

	/** The latest load: an answer for a page the visitor has left must not replace the current one. */
	let latest = 0;
	async function load() {
		const mine = ++latest;
		const wanted = id;
		try {
			const found = await service.findOne(wanted);
			if (mine !== latest) return;
			track = found;
			status = found ? 'ready' : 'notfound';
		} catch {
			if (mine === latest) status = 'error';
		}
	}

	async function loadAudio() {
		const wanted = id;
		const found = await service.findAudio(wanted);
		if (wanted === id && found) audio = found.status;
	}

	$effect(() => {
		void id;
		track = null;
		audio = undefined;
		sheetOpen = false;
		status = 'loading';
		void load();
		return () => latest++;
	});
	$effect(() => waveformWatch.watch(id));
	// Audio in a format the server converts is played once the server says it is ready
	$effect(() => {
		if (track && CONVERTED_FORMATS.includes(track.format)) void loadAudio();
	});

	// Performances come from the identification and from edits; the Set and the waveform follow their own events
	onMount(() =>
		refreshOnLive(
			live,
			['track.indexed', 'performance.changed', 'set.changed', 'album.changed'],
			() => void load()
		)
	);
	onMount(() =>
		live.on('audio.prepared', ({ id: prepared }) => prepared === id && void loadAudio())
	);

	const performances = $derived(track?.performances ?? []);
	const loaded = $derived(!!track && player.isLoaded(track.id));
	const playing = $derived(!!track && player.isPlaying(track.id));
	const playable = $derived(
		!!track && !track.catalogue && (!CONVERTED_FORMATS.includes(track.format) || audio === 'READY')
	);
	const duration = $derived(loaded ? player.knownDuration : (track?.durationSeconds ?? 0));
	const starts = $derived(
		performances.map((p) => ({ seconds: p.startOffsetSeconds, name: tuneName(p) }))
	);
	const hasSheet = $derived(performances.some((p) => p.abc));
	const unresolved = $derived(performances.some((p) => !p.tuneId));
	const lastLoadedTime = $derived(loaded ? player.currentTime : 0);

	/** Where the Track plays from: the player's queue when it is on it, so Next and Previous keep going. */
	function placement(current: Track): { queue: PlayerTrack[]; index: number } {
		const index = player.queue.findIndex((t) => t.id === current.id);
		return index >= 0 ? { queue: player.queue, index } : { queue: [current], index: 0 };
	}

	function play() {
		if (!track || !playable) return;
		const { queue, index } = placement(track);
		player.playFrom(queue, index);
	}

	function playFromOffset(seconds: number) {
		if (!track || !playable) return;
		const { queue, index } = placement(track);
		player.playFromOffset(queue, index, seconds);
	}

	/** A click on the waveform: seeks the loaded Track, or starts it at that point. */
	function seekTo(fraction: number) {
		if (!track || !playable) return;
		const { queue, index } = placement(track);
		player.playFrom(queue, index, fraction);
	}

	/** The room a marker's label has, up to the next marker, as a share of the width (0 to 100). */
	function room(index: number): number {
		const next = starts[index + 1]?.seconds ?? duration;
		return Math.max(0, ((next - starts[index].seconds) / duration) * 100);
	}

	const quietButton = 'btn-quiet';
</script>

<svelte:head>
	<title>Tune Lad - {track?.title ?? 'Track'}</title>
</svelte:head>

<section class="flex flex-col gap-6">
	<a href={resolve('/tracks')} class="text-sm font-medium text-ink-muted hover:text-ink">
		← Tracks
	</a>

	{#if status === 'loading'}
		<p class="text-ink-muted" role="status">Loading…</p>
	{:else if status === 'notfound'}
		<h1 class="text-3xl font-bold tracking-tight">Track not found</h1>
	{:else if status === 'error' || !track}
		<p role="alert" class="rounded-md bg-danger-soft px-3 py-2 text-sm text-danger">
			The track could not be loaded.
		</p>
	{:else}
		<div class="grid gap-8 lg:grid-cols-[minmax(0,1fr)_16rem]">
			<div class="flex min-w-0 flex-col gap-6">
				<header class="flex flex-col gap-4 sm:flex-row sm:items-end">
					<div
						class="flex h-32 w-32 shrink-0 items-center justify-center rounded-md bg-nested text-4xl font-bold text-ink-muted sm:h-44 sm:w-44 sm:text-5xl"
						aria-hidden="true"
						data-testid="track-artwork"
					>
						{artworkInitials(track.title)}
					</div>
					<div class="min-w-0">
						<p class="text-xs font-medium text-ink-muted">Track</p>
						<h1 class="text-3xl font-bold tracking-tight break-words sm:text-4xl">{track.title}</h1>
						<p class="mt-2 text-sm text-ink-muted" data-testid="track-subtitle">
							{#if track.artist}
								{#if track.artistId}
									<a
										href={resolve(`/artists/${encodeURIComponent(track.artistId)}` as '/')}
										class="font-semibold text-ink underline decoration-ink-muted underline-offset-2 hover:decoration-ink focus-visible:decoration-ink"
									>
										{track.artist}
									</a>
								{:else}
									<span class="font-semibold text-ink">{track.artist}</span>
								{/if}
							{/if}
							{#if track.album}
								{#if track.artist}<span aria-hidden="true"> · </span>{/if}
								{#if track.albumId}
									<a
										href={resolve('/albums/[id]', { id: track.albumId })}
										class="hover:text-ink hover:underline"
									>
										{track.album}
									</a>
								{:else}
									{track.album}
								{/if}
							{/if}
							{#if track.durationSeconds}
								<span aria-hidden="true"> · </span>{formatDuration(track.durationSeconds)}
							{/if}
						</p>
						{#if track.set}
							<p class="mt-1 text-sm text-ink-muted" data-testid="track-set">
								Set:
								<a
									href={resolve('/sets/[id]', { id: track.set.id })}
									class="font-semibold text-ink underline decoration-ink-muted underline-offset-2 hover:decoration-ink focus-visible:decoration-ink"
								>
									{setTitle(track.set)}
								</a>
							</p>
						{/if}
					</div>
				</header>

				<div class="flex flex-wrap items-center gap-2">
					<button
						type="button"
						class="inline-flex h-14 w-14 shrink-0 items-center justify-center rounded-full bg-accent text-on-accent transition-colors hover:bg-accent-strong focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent disabled:cursor-not-allowed disabled:opacity-50"
						aria-label="{playing ? 'Pause' : 'Play'} {track.title}"
						disabled={!playable}
						onclick={play}
					>
						<Icon name={playing ? 'pause' : 'play'} class="h-7 w-7" />
					</button>
					<FavouriteButton trackId={track.id} title={track.title} />
					<AddToPlaylist trackId={track.id} title={track.title} />
					{#if track.set}
						<a href={resolve('/sets/[id]', { id: track.set.id })} class={quietButton}>Open set</a>
					{:else if unresolved}
						<button
							type="button"
							class={quietButton}
							disabled
							aria-describedby="open-set-reason"
							title="Resolve every tune to get a set"
						>
							Open set
						</button>
						<span id="open-set-reason" class="text-xs text-ink-muted">
							Resolve every tune to get a set
						</span>
					{/if}
					{#if (track.tags ?? []).length}
						<p class="ml-auto text-sm text-ink-muted">
							{#each track.tags ?? [] as tag, i (tag)}{i > 0 ? ' · ' : ''}#{tag}{/each}
						</p>
					{/if}
				</div>

				{#if track.description}
					<p class="whitespace-pre-line">{track.description}</p>
				{/if}

				<div class="card p-4" data-testid="track-waveform">
					<Waveform
						peaks={waveformWatch.peaks}
						label={track.title}
						valuetext={seekValueText(lastLoadedTime, duration, starts)}
						progress={loaded && duration > 0 ? player.currentTime / duration : 0}
						{duration}
						starts={starts.map((s) => s.seconds)}
						onseek={seekTo}
					/>
					<div class="relative mt-1 flex items-start justify-between gap-4">
						<div class="relative h-11 min-w-0 flex-1">
							{#if duration > 0 && playable}
								{#each starts as start, i (i)}
									<button
										type="button"
										class="absolute top-0 h-11 truncate border-l-2 border-accent pl-1.5 text-left text-xs text-ink-muted hover:text-ink focus-visible:outline-2 focus-visible:outline-accent"
										style:left="{Math.min(100, (start.seconds / duration) * 100)}%"
										style:max-width="{room(i)}%"
										aria-label="Play {start.name} from {formatOffset(start.seconds)}"
										data-testid="marker"
										onclick={() => playFromOffset(start.seconds)}
									>
										{i + 1} · {start.name}
									</button>
								{/each}
							{/if}
						</div>
						{#if duration > 0}
							<p class="pt-2 text-xs whitespace-nowrap text-ink-muted tabular-nums">
								{formatTime(lastLoadedTime)} / {formatTime(duration)}
							</p>
						{/if}
					</div>
				</div>

				{#if performances.length}
					<section aria-labelledby="tunes-heading">
						<h2 id="tunes-heading" class="text-lg font-semibold">Tunes in this track</h2>
						<ol class="mt-2 divide-y divide-line border-y border-line">
							{#each performances as performance (performance.position)}
								{@const name = tuneName(performance)}
								{@const offset = formatOffset(performance.startOffsetSeconds)}
								<li
									class="flex flex-wrap items-center gap-x-4 gap-y-1 py-2"
									data-testid="performance"
								>
									<span class="w-6 text-right text-ink-muted tabular-nums">
										{performance.position}.
									</span>
									<span class="min-w-0 flex-1 basis-40 break-words">
										{#if performance.tuneId}
											<a
												href={resolve('/tunes/[id]', { id: performance.tuneId })}
												class="font-medium text-ink underline decoration-ink-muted underline-offset-2 hover:decoration-ink focus-visible:decoration-ink"
											>
												{name}
											</a>
										{:else}
											{name}
											<span class="text-ink-muted">(not in the catalogue)</span>
										{/if}
										{#if performance.danceType}
											<span class="text-ink-muted capitalize">{performance.danceType}</span>
										{/if}
									</span>
									{#if playable}
										<button
											type="button"
											class="hit gap-1 rounded-full px-2 text-ink-muted tabular-nums hover:bg-canvas hover:text-ink focus-visible:outline-2 focus-visible:outline-accent pointer-fine:min-h-11"
											aria-label="Play {name} from {offset}"
											data-testid="performance-start"
											onclick={() => playFromOffset(performance.startOffsetSeconds)}
										>
											<Icon name="play" class="h-3 w-3" />
											<span aria-hidden="true">{offset}</span>
										</button>
									{:else}
										<span class="text-ink-muted tabular-nums" data-testid="performance-start">
											<span class="sr-only">starts at</span>
											{offset}
										</span>
									{/if}
									{#if performance.key}
										<span class="text-ink-muted">key {performance.key}</span>
									{/if}
									<IdentificationBadge state={performance.identification} />
									{#if performance.tuneId}
										<a
											href={resolve(`/sets?tuneId=${encodeURIComponent(performance.tuneId)}`)}
											class="hit rounded-sm px-1 text-sm text-ink-muted hover:text-ink hover:underline pointer-fine:min-h-11"
										>
											Sets with this tune<span class="sr-only"> {name}</span>
										</a>
									{/if}
									{#if performance.notes}
										<p class="basis-full pl-10 whitespace-pre-line text-ink-muted">
											{performance.notes}
										</p>
									{/if}
								</li>
							{/each}
						</ol>
					</section>
				{/if}

				{#if hasSheet}
					<div>
						<button
							type="button"
							class="hit gap-1 px-1 text-sm font-medium text-ink-muted hover:text-ink pointer-fine:min-h-11"
							aria-expanded={sheetOpen}
							aria-controls="track-sheets"
							onclick={() => (sheetOpen = !sheetOpen)}
						>
							Transcriptions
							<Icon
								name="chevron"
								class="h-4 w-4 transition-transform {sheetOpen ? 'rotate-180' : ''}"
							/>
						</button>
						{#if sheetOpen}
							<div id="track-sheets" class="mt-3 flex flex-col gap-4">
								{#each performances as performance (performance.position)}
									{#if performance.abc}
										<AbcViewer abc={performance.abc} title={tuneName(performance)} />
									{/if}
								{/each}
							</div>
						{/if}
					</div>
				{/if}

				<Comments subject="tracks" id={track.id} />
			</div>

			{#if player.queue.length}
				<aside aria-labelledby="up-next-heading" class="lg:border-l lg:border-line lg:pl-6">
					<h2 id="up-next-heading" class="text-lg font-semibold">Up next</h2>
					<ol class="mt-2 flex flex-col gap-1" data-testid="up-next">
						{#each player.queue as queued, i (queued.id)}
							<li>
								<button
									type="button"
									class="flex min-h-11 w-full items-center gap-3 rounded-md px-2 text-left hover:bg-surface focus-visible:outline-2 focus-visible:outline-accent {player.isLoaded(
										queued.id
									)
										? 'bg-accent-soft'
										: ''}"
									aria-label="Play {queued.title}"
									onclick={() => player.playFrom(player.queue, i)}
								>
									<span class="h-9 w-9 shrink-0 rounded-sm bg-nested" aria-hidden="true"></span>
									<span class="min-w-0 leading-tight">
										<span
											class="block truncate text-sm font-medium {player.isLoaded(queued.id)
												? 'text-accent-ink'
												: ''}"
										>
											{queued.title}
										</span>
										{#if queued.artist}
											<span class="block truncate text-xs text-ink-muted">
												{queued.artist}{player.isPlaying(queued.id) ? ' · playing' : ''}
											</span>
										{/if}
									</span>
								</button>
							</li>
						{/each}
					</ol>
				</aside>
			{/if}
		</div>
	{/if}
</section>
