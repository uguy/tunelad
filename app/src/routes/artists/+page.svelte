<script lang="ts">
	import { resolve } from '$app/paths';
	import { onMount } from 'svelte';
	import { artistList as artists } from '#lib/artistList.svelte.js';
	import type { ArtistChip, ArtistSort } from '#lib/artists.js';
	import EmptyState from '#lib/ui/EmptyState.svelte';
	import InfiniteScroll from '#lib/ui/InfiniteScroll.svelte';
	import PageHeader from '#lib/ui/PageHeader.svelte';
	import { chip, chipOn, chipOff, pill, countLabel } from '#lib/ui/lists.js';
	import { pageSearch } from '#lib/pageSearch.svelte.js';
	import ArtistRow from './ArtistRow.svelte';

	const options: { id: ArtistChip; label: string }[] = [
		{ id: 'all', label: 'All' },
		{ id: 'band', label: 'Bands' },
		{ id: 'musician', label: 'Musicians' },
		{ id: 'none', label: 'Unclassified' },
		{ id: 'needsInfo', label: 'Needs info' }
	];
	const sorts: { id: ArtistSort; label: string }[] = [
		{ id: 'tracks', label: 'Most tracks' },
		{ id: 'albums', label: 'Most albums' },
		{ id: 'tunes', label: 'Most tunes' },
		{ id: 'name', label: 'Name' }
	];

	/** How long to wait after a keystroke before asking the server (milliseconds). */
	const TYPING_DELAY = 250;

	let timer: ReturnType<typeof setTimeout> | undefined;

	onMount(() => {
		void artists.load();
		return artists.follow();
	});

	/** A chip or a sort starts the list over at once. */
	function changed() {
		clearTimeout(timer);
		void artists.load();
	}

	/** Words wait for the typing to pause. */
	function typed() {
		clearTimeout(timer);
		timer = setTimeout(() => void artists.load(), TYPING_DELAY);
	}

	// The filter by name is the header's field
	let searched = pageSearch.text;
	$effect(() => {
		if (pageSearch.text === searched) return;
		searched = pageSearch.text;
		artists.name = pageSearch.text;
		typed();
	});
	onMount(() => () => (pageSearch.text = ''));

	// A pending search must not fire after the visitor has left
	$effect(() => () => clearTimeout(timer));

	const count = $derived(artists.list.items.length);
</script>

<svelte:head>
	<title>Tune Lad - Artists</title>
</svelte:head>

<section class="flex w-full flex-col gap-4">
	<PageHeader
		title="Artists"
		count={artists.list.status === 'ready' && count > 0
			? countLabel(count, artists.list.hasMore, 'artist', 'artists')
			: undefined}
	/>

	<div class="flex flex-wrap items-center justify-between gap-3">
		<div role="group" aria-label="Show artists" class="flex flex-wrap gap-2">
			{#each options as option (option.id)}
				<button
					type="button"
					class="{chip} {artists.chip === option.id ? chipOn : chipOff}"
					aria-pressed={artists.chip === option.id}
					onclick={() => {
						artists.chip = option.id;
						changed();
					}}
				>
					{option.label}
				</button>
			{/each}
		</div>
		<div role="search" class="flex w-full flex-wrap gap-2 sm:w-auto">
			<label class="sr-only" for="artist-instrument-filter">Filter by instrument</label>
			<input
				id="artist-instrument-filter"
				class="{pill} block min-w-0 flex-1 sm:w-48 sm:flex-none"
				type="search"
				placeholder="Filter by instrument"
				bind:value={artists.instrument}
				oninput={typed}
			/>
			<label class="sr-only" for="artist-sort">Sort by</label>
			<select id="artist-sort" class={pill} bind:value={artists.sort} onchange={changed}>
				{#each sorts as sort (sort.id)}
					<option value={sort.id}>Sort: {sort.label}</option>
				{/each}
			</select>
		</div>
	</div>

	{#if artists.list.status === 'error' && count === 0}
		<p role="alert" class="rounded-md bg-danger-soft px-3 py-2 text-sm text-danger">
			The artists could not be loaded.
		</p>
	{:else if artists.list.status === 'ready' && count === 0}
		{#if artists.filtering}
			<EmptyState
				title={artists.name.trim()
					? `No results for "${artists.name.trim()}"`
					: 'No artists match these filters'}
			>
				<button
					type="button"
					class="btn-quiet"
					onclick={() => {
						pageSearch.text = '';
						artists.clearFilters();
						changed();
					}}
				>
					Clear filters
				</button>
			</EmptyState>
		{:else}
			<EmptyState title="No artists yet">
				Artists appear as tracks are <a
					href={resolve('/tracks/upload')}
					class="font-medium text-accent-ink underline"
				>
					uploaded or imported
				</a>.
			</EmptyState>
		{/if}
	{:else}
		<div class="flex flex-col">
			<div
				aria-hidden="true"
				class="mb-1 hidden grid-cols-[minmax(0,1fr)_7rem_4rem_4rem_4rem_10rem] gap-x-4 border-b border-line px-3 py-2 text-xs font-medium tracking-wide text-ink-muted uppercase sm:grid"
			>
				<span>Name</span>
				<span>Kind</span>
				<span>Tracks</span>
				<span>Albums</span>
				<span>Tunes</span>
				<span>Profile</span>
			</div>
			<ul aria-label="artists">
				{#each artists.list.items as artist (artist.id)}
					<ArtistRow {artist} />
				{/each}
			</ul>
		</div>
		<InfiniteScroll list={artists.list} label="artists" />
	{/if}
	<p class="sr-only" role="status">
		{artists.list.status === 'ready' ? `${count} artists shown` : ''}
	</p>
</section>
