<script lang="ts">
	import { resolve } from '$app/paths';
	import { formatReleaseDate, formatTotalDuration, type Album } from '#lib/albums.svelte.js';
	import Icon from '#lib/Icon.svelte';
	import FoundBy from '#lib/ui/FoundBy.svelte';
	import SearchTheNet from '#lib/ui/SearchTheNet.svelte';
	import { session } from '#lib/session.svelte.js';
	import AlbumCover from './AlbumCover.svelte';

	interface Props {
		album: Album;
		/** Whether the album has a track to play. */
		playable: boolean;
		onplay: () => void;
		/** "Edit album" was activated; offered to a logged-in account only. */
		onedit: () => void;
		/** "Add tracks" was activated; offered to a logged-in account only. */
		onadd: () => void;
		/** "Search the net" was activated; answers with what to tell the reader. Offered to a logged-in account only. */
		onsearch: () => Promise<string>;
	}

	let { album, playable, onplay, onedit, onadd, onsearch }: Props = $props();

	const count = $derived(album.trackCount ?? album.tracks?.length ?? 0);
	const withoutAudio = $derived(
		count - (album.playableTrackCount ?? (album.tracks ?? []).filter((t) => !t.catalogue).length)
	);
	const foundCover = $derived(!!album.coverSource && album.coverSource !== 'declared');
	const facts = $derived(
		[
			`${count} ${count === 1 ? 'track' : 'tracks'}`,
			formatTotalDuration(album.durationSeconds),
			withoutAudio > 0 ? `${withoutAudio} without audio` : ''
		].filter(Boolean)
	);
</script>

<header class="flex flex-col gap-6" data-testid="album-header">
	<div class="flex flex-col items-start gap-5 sm:flex-row sm:items-end">
		<AlbumCover {album} alt="{album.title} cover" class="w-44 shrink-0 shadow-md sm:w-52" />
		<div class="min-w-0">
			<p class="text-sm font-medium text-ink-muted">Album</p>
			<h1 class="text-4xl font-bold tracking-tight text-balance">{album.title}</h1>
			<p class="mt-2 text-ink-muted">
				{#if album.artist}
					{#if album.artistId}
						<a
							href={resolve(`/artists/${encodeURIComponent(album.artistId)}` as '/')}
							class="font-semibold text-ink hover:underline"
						>
							{album.artist}
						</a>
					{:else}
						<span class="font-semibold text-ink">{album.artist}</span>
					{/if}
				{/if}
				{#if album.releaseDate}
					{#if album.artist}<span aria-hidden="true" class="mx-1">·</span>{/if}{formatReleaseDate(
						album.releaseDate
					)}
					<FoundBy source={album.releaseDateSource} />
				{/if}
				{#each facts as fact, i (fact)}
					{#if i > 0 || album.artist || album.releaseDate}<span aria-hidden="true" class="mx-1">
							·
						</span>{/if}{fact}
				{/each}
			</p>
			{#if album.coverUrl && foundCover}
				<p class="mt-1 text-xs text-ink-muted" data-testid="cover-mark">
					Cover <FoundBy source={album.coverSource} />
				</p>
			{/if}
		</div>
	</div>

	<div class="flex flex-wrap items-center gap-3">
		<button
			type="button"
			class="inline-flex h-14 w-14 items-center justify-center rounded-full bg-accent text-on-accent shadow-sm transition-colors hover:bg-accent-strong disabled:cursor-not-allowed disabled:bg-chip disabled:text-ink-muted"
			aria-label="Play album"
			disabled={!playable}
			onclick={onplay}
		>
			<Icon name="play" class="h-7 w-7" />
		</button>
		{#if session.account}
			<button type="button" class="btn-quiet" onclick={onedit}>Edit album</button>
			<button type="button" class="btn-quiet" onclick={onadd}>Add tracks</button>
			<SearchTheNet
				search={onsearch}
				unavailable={album.artist?.trim() && album.title?.trim()
					? ''
					: 'Give the album an artist and a title to search the net.'}
			/>
		{/if}
	</div>

	{#if album.description}
		<p class="max-w-prose whitespace-pre-line" data-testid="album-description">
			{album.description}
		</p>
	{/if}
</header>
