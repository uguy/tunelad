<script lang="ts">
	import { page } from '$app/state';
	import { resolve } from '$app/paths';
	import { onMount } from 'svelte';
	import AbcViewer from '#lib/AbcViewer.svelte';
	import Comments from '#lib/Comments.svelte';
	import { AlbumService, type Album } from '#lib/albums.svelte.js';
	import RecordedBy from '#lib/RecordedBy.svelte';
	import { formatKey } from '#lib/keys.js';
	import { foundMessage } from '#lib/enrichment.js';
	import { session } from '#lib/session.svelte.js';
	import FoundBy from '#lib/ui/FoundBy.svelte';
	import SearchTheNet from '#lib/ui/SearchTheNet.svelte';
	import { live } from '#lib/live.svelte.js';
	import { refreshOnLive } from '#lib/liveRefresh.js';
	import HeardIn from './HeardIn.svelte';
	import IdentificationBadge from '../../tracks/IdentificationBadge.svelte';
	import { formatOffset } from '#lib/offset.js';
	import TuneService, { type Tune, type TunePerformance } from '../Tunes.js';

	const service = new TuneService();
	const albumService = new AlbumService();
	const id = $derived(page.params.id ?? '');

	let tune = $state.raw<Tune | null>(null);
	let performances = $state.raw<TunePerformance[]>([]);
	/** The Albums with a Track that has this Tune, Catalogue Tracks included. */
	let albums = $state.raw<Album[]>([]);
	/** Only Performances with a Transcription draw a sheet. */
	const sheets = $derived(performances.filter((p) => p.abc?.trim()));
	/** Who found the author, transcription and key that "Search the net" filled, by detail; the server keeps no more. */
	let foundSources = $state.raw<Record<string, string>>({});
	let status = $state<'loading' | 'ready' | 'notfound' | 'error'>('loading');

	async function load() {
		try {
			[tune, performances, albums] = await Promise.all([
				service.findOne(id),
				service.performances(id),
				albumService.ofTune(id)
			]);
			status = tune ? 'ready' : 'notfound';
		} catch {
			status = 'error';
		}
	}

	onMount(load);

	/** "Search the net": the answer holds the Tune as it now is, and who found what. */
	async function searchTheNet(): Promise<string> {
		const found = await service.enrich(id);
		tune = found.tune;
		foundSources = { ...foundSources, ...found.sources };
		return foundMessage(found);
	}

	// Performances come from any Track, so any Track's change may concern this Tune; also what was missed offline
	onMount(() =>
		refreshOnLive(live, ['performance.changed', 'tune.changed', 'album.changed'], () => void load())
	);
</script>

<svelte:head>
	<title>Tune Lad - {tune?.name ?? 'Tune'}</title>
</svelte:head>

<section class="mx-auto flex w-full max-w-3xl flex-col gap-6">
	<a href={resolve('/tunes')} class="text-sm font-medium text-ink-muted hover:text-ink">← Tunes</a>

	{#if status === 'loading'}
		<p class="text-ink-muted" role="status">Loading…</p>
	{:else if status === 'notfound'}
		<h1 class="text-3xl font-bold tracking-tight">Tune not found</h1>
	{:else if status === 'error' || !tune}
		<p role="alert" class="rounded-md bg-danger-soft px-3 py-2 text-sm text-danger">
			The tune could not be loaded.
		</p>
	{:else}
		<div>
			<h1 class="text-3xl font-bold tracking-tight">{tune.name}</h1>
			<dl class="mt-3 flex flex-wrap gap-x-6 gap-y-1 text-sm text-ink-muted">
				<div class="flex gap-1">
					<dt class="sr-only">Dance type</dt>
					<dd class="capitalize">{tune.danceType}</dd>
				</div>
				{#if tune.key}<div class="flex gap-1">
						<dt>Key</dt>
						<dd class="text-ink">{formatKey(tune.key)} <FoundBy source={foundSources.key} /></dd>
					</div>{/if}
				{#if tune.author}<div class="flex gap-1">
						<dt>Author</dt>
						<dd class="text-ink">{tune.author} <FoundBy source={foundSources.author} /></dd>
					</div>{/if}
				{#if tune.aliases.length > 0}
					<div class="flex gap-1">
						<dt>Also known as</dt>
						<dd class="text-ink">{tune.aliases.join(', ')}</dd>
					</div>
				{/if}
				{#if tune.sourceId}
					<div>
						<a
							class="underline hover:text-ink"
							href="https://thesession.org/tunes/{tune.sourceId}"
							rel="external noopener"
							target="_blank"
						>
							On thesession.org<span class="sr-only"> (opens in a new tab)</span>
						</a>
					</div>
				{/if}
			</dl>
			{#if session.account}
				<div class="mt-3 flex flex-wrap items-center gap-3">
					<SearchTheNet search={searchTheNet} />
				</div>
			{/if}
		</div>
		<RecordedBy {performances} />
		{#if albums.length > 0}
			<section aria-labelledby="albums-heading">
				<h2 id="albums-heading" class="text-lg font-semibold">On albums</h2>
				<ul class="mt-2 flex flex-col gap-1 text-sm">
					{#each albums as album (album.id)}
						<li>
							<a class="underline hover:text-ink" href={resolve('/albums/[id]', { id: album.id })}>
								{album.title}
							</a>
							<span class="text-ink-muted">by {album.artist}</span>
						</li>
					{/each}
				</ul>
			</section>
		{/if}
		<HeardIn {id} />
		{#if sheets.length > 0}
			{#each sheets as performance (`${performance.trackId}-${performance.position}`)}
				<section class="flex flex-col gap-2">
					<h2 class="text-lg font-semibold">
						{performance.trackTitle}{#if performance.artist}<span
								class="font-normal text-ink-muted"
							>
								by {performance.artist}
							</span>{/if}
					</h2>
					<p class="text-sm text-ink-muted">
						{#if performance.key}Key {formatKey(performance.key)} ·
						{/if}<a
							class="underline hover:text-ink"
							href={resolve(
								`/tracks?play=${encodeURIComponent(performance.trackId)}&t=${performance.startOffsetSeconds}`
							)}
						>
							Play from {formatOffset(performance.startOffsetSeconds)}<span class="sr-only">
								in {performance.trackTitle}
							</span>
						</a>
						<IdentificationBadge state={performance.identification} />
					</p>
					{#if performance.notes}
						<p class="text-sm whitespace-pre-line text-ink-muted">{performance.notes}</p>
					{/if}
					<AbcViewer
						abc={performance.abc}
						title="{tune.name} as played in {performance.trackTitle}"
					/>
				</section>
			{/each}
		{:else}
			<h2 class="sr-only">Reference transcription</h2>
			{#if tune.abc && foundSources.abc}<p class="text-xs text-ink-muted">
					Reference transcription <FoundBy source={foundSources.abc} />
				</p>{/if}
			<AbcViewer abc={tune.abc} title={tune.name} />
		{/if}
		<Comments subject="tunes" {id} />
	{/if}
</section>
