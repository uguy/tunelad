<script lang="ts">
	import { resolve } from '$app/paths';
	import { onMount } from 'svelte';
	import {
		AlbumService,
		albums,
		playAlbum,
		type Album,
		type AudioFilter
	} from '#lib/albums.svelte.js';
	import { session } from '#lib/session.svelte.js';
	import InfiniteScroll from '#lib/ui/InfiniteScroll.svelte';
	import EmptyState from '#lib/ui/EmptyState.svelte';
	import PageHeader from '#lib/ui/PageHeader.svelte';
	import AlbumCard from './AlbumCard.svelte';

	const service = new AlbumService();
	const chips: { id: AudioFilter; label: string }[] = [
		{ id: 'all', label: 'All' },
		{ id: 'complete', label: 'Complete' },
		{ id: 'missing', label: 'Missing audio' }
	];

	const shown = $derived(albums.shown);

	/** The album whose tracks are being fetched to be played. */
	let starting = $state<string | null>(null);
	let playError = $state('');

	onMount(() => {
		void albums.load();
		return albums.follow();
	});

	// The list has no filter of its own: while one is active every page is loaded, so no match stays unseen
	$effect(() => {
		void albums.list.items;
		void albums.filtering;
		void albums.loadRemainingWhileFiltering();
	});

	/** The list gives no tracks: the album is fetched whole to queue them. */
	async function play(album: Album) {
		playError = '';
		starting = album.id;
		try {
			const whole = await service.get(album.id);
			if (!whole || !playAlbum(whole)) playError = `${album.title} has no audio to play yet.`;
		} catch {
			playError = `${album.title} could not be played.`;
		} finally {
			starting = null;
		}
	}
</script>

<svelte:head>
	<title>Tune Lad - Albums</title>
</svelte:head>

<section class="mx-auto flex w-full max-w-6xl flex-col gap-6">
	<PageHeader title="Albums" subtitle="Releases and the tracks on them, with or without audio.">
		{#snippet actions()}
			{#if session.account}
				<a href={resolve('/albums/new')} class="btn-accent">Add an album</a>
			{/if}
		{/snippet}
	</PageHeader>

	<div class="flex flex-wrap items-center justify-between gap-3">
		<div role="group" aria-label="Show albums" class="flex flex-wrap gap-2">
			{#each chips as chip (chip.id)}
				<button
					type="button"
					class="hit rounded-full px-4 text-sm font-medium transition-colors {albums.audio ===
					chip.id
						? 'bg-accent-soft text-accent-ink'
						: 'bg-chip text-ink-muted hover:text-ink'}"
					aria-pressed={albums.audio === chip.id}
					onclick={() => (albums.audio = chip.id)}
				>
					{chip.label}
				</button>
			{/each}
		</div>
		<div role="search" class="w-full sm:w-72">
			<label class="sr-only" for="album-filter">Filter by title or artist</label>
			<input
				id="album-filter"
				class="block w-full rounded-full border-line px-4 text-sm focus:border-accent focus:ring-accent"
				type="search"
				placeholder="Filter by title or artist"
				bind:value={albums.text}
			/>
		</div>
	</div>

	{#if playError}
		<p role="alert" class="rounded-md bg-danger-soft px-3 py-2 text-sm text-danger">{playError}</p>
	{/if}

	{#if albums.list.status === 'error' && albums.list.items.length === 0}
		<p role="alert" class="rounded-md bg-danger-soft px-3 py-2 text-sm text-danger">
			The albums could not be loaded.
		</p>
	{:else if albums.list.status === 'ready' && shown.length === 0 && !albums.list.hasMore}
		{#if albums.filtering}
			<EmptyState
				title={albums.text.trim()
					? `No results for "${albums.text.trim()}"`
					: 'No albums match this chip'}
			>
				<button type="button" class="btn-quiet" onclick={() => albums.clearFilters()}>
					Clear filters
				</button>
			</EmptyState>
		{:else}
			<EmptyState title="No albums yet">
				{#if session.account}
					<a href={resolve('/albums/new')} class="font-medium text-accent-ink underline">
						Add an album
					</a>
				{:else}
					Albums appear as tracks are uploaded or imported.
				{/if}
			</EmptyState>
		{/if}
	{:else}
		<ul
			class="grid grid-cols-2 gap-x-2 gap-y-4 sm:grid-cols-3 md:grid-cols-4 xl:grid-cols-5 2xl:grid-cols-6"
			aria-label="albums"
		>
			{#each shown as album (album.id)}
				<AlbumCard {album} busy={starting === album.id} onplay={() => void play(album)} />
			{/each}
		</ul>
		<InfiniteScroll list={albums.list} label="albums" />
	{/if}
	<p class="sr-only" role="status">
		{albums.list.status === 'ready' ? `${shown.length} albums shown` : ''}
	</p>
</section>
