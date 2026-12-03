<script lang="ts">
	import TrackList from './component/TrackList.svelte';
	import CollectionTabs from './component/CollectionTabs.svelte';
	import { player } from '#lib/player.svelte.js';
	import { session } from '#lib/session.svelte.js';
	import { live } from '#lib/live.svelte.js';
	import { refreshOnLive } from '#lib/liveRefresh.js';
	import { resolve } from '$app/paths';
	import { page } from '$app/state';
	import { onMount } from 'svelte';

	import { PagedList } from '#lib/paging.svelte.js';
	import EmptyState from '#lib/ui/EmptyState.svelte';
	import InfiniteScroll from '#lib/ui/InfiniteScroll.svelte';
	import SelectionBar from '#lib/ui/SelectionBar.svelte';
	import ViewSwitch from '#lib/ui/ViewSwitch.svelte';
	import { trackSelection } from '#lib/selection.svelte.js';
	import SelectionActions from './component/SelectionActions.svelte';

	import TrackService, { type Track } from './Tracks.js';

	const trackService = new TrackService();
	const selection = trackSelection;
	let query = $state('');
	// The search text of the tracks shown, which is not the text typed since: live updates reload with this one
	let shownQuery = $state('');
	// The review queue (tracks lacking an album or a set) replaces the search results while on
	let reviewing = $state(false);
	const list = new PagedList((after) =>
		reviewing ? trackService.findReview(after) : trackService.findAll(shownQuery, after)
	);
	// A track just uploaded comes first, until search finds it: the upload page hands it over in the page state.
	let uploaded = $state.raw<Track | undefined>(page.state.uploaded);
	let tracks = $derived(
		shownQuery === '' && !reviewing ? withUploaded(list.items, uploaded) : list.items
	);

	function withUploaded(loaded: Track[], handedOver: Track | undefined): Track[] {
		return handedOver && !loaded.some((t) => t.id === handedOver.id)
			? [handedOver, ...loaded]
			: loaded;
	}

	/** Seconds to start at from a `t` query value; anything not a non-negative number starts at 0. */
	function startTime(t: string | null): number {
		const seconds = Number(t);
		return t !== null && Number.isFinite(seconds) && seconds > 0 ? seconds : 0;
	}

	// Deep link: /tracks?play=<id>&t=<seconds> loads the player on that track at that time.
	// Read in the browser only, since the page is prerendered without query parameters.
	onMount(async () => {
		await list.reset();
		const trackId = page.url.searchParams.get('play');
		if (trackId) {
			const listed = tracks.find((t) => t.id === trackId) ?? null;
			player.play(trackId, startTime(page.url.searchParams.get('t')), listed);
			// A track that is not listed is fetched, for the player bar to show its title
			if (!listed) {
				trackService.findOne(trackId).then((track) => {
					if (track && player.isLoaded(track.id)) player.track = track;
				});
			}
		}
	});

	function toggleReview() {
		selection.clear();
		reviewing = !reviewing;
		void list.reset();
	}

	function search() {
		selection.clear();
		reviewing = false;
		shownQuery = query;
		void list.reset();
	}

	// Other users' uploads, edits and deletions, and what was missed while the live connection was down: the pages
	// loaded are read again as search finds them now, and a failed reload keeps the list.
	onMount(() =>
		refreshOnLive(live, ['track.indexed', 'track.unindexed'], () => void list.reload())
	);

	function replaceTrack(track: Track) {
		// Search catches up a few seconds later: show the server's answer right away
		const merge = (t: Track) => (t.id === track.id ? { ...t, ...track } : t);
		list.items = list.items.map(merge);
		if (uploaded) uploaded = merge(uploaded);
	}

	function removeTrack(trackId: string) {
		list.items = list.items.filter((t) => t.id !== trackId);
		if (uploaded?.id === trackId) uploaded = undefined;
	}

	function clearSearch() {
		query = '';
		search();
	}

	function searchTag(tag: string) {
		query = tag;
		search();
	}
</script>

<svelte:head>
	<title>Tune Lad - Tracks</title>
</svelte:head>

<section class="flex w-full flex-col gap-6">
	<div class="flex flex-col gap-4">
		<div class="flex items-center justify-between gap-4">
			<h1 class="text-3xl font-bold tracking-tight">Tracks</h1>
			<div class="shrink-0">
				{#if session.account}
					<a href={resolve('/tracks/upload')} class="btn-accent">Upload</a>
				{:else}
					<!-- Served by the server, not the SPA router: it lists the login providers -->
					<a href="/login" rel="external" class="btn-quiet">Log in to upload</a>
				{/if}
			</div>
		</div>
		<div><CollectionTabs /></div>
	</div>

	<form
		role="search"
		onsubmit={(event) => {
			event.preventDefault();
			search();
		}}
	>
		<label for="search-input" class="sr-only">Search</label>
		<div class="relative">
			<div class="pointer-events-none absolute inset-y-0 start-0 flex items-center ps-4">
				<svg
					class="h-4 w-4 text-ink-muted"
					aria-hidden="true"
					xmlns="http://www.w3.org/2000/svg"
					fill="none"
					viewBox="0 0 24 24"
				>
					<path
						stroke="currentColor"
						stroke-linecap="round"
						stroke-width="2"
						d="m21 21-3.5-3.5M17 10a7 7 0 1 1-14 0 7 7 0 0 1 14 0Z"
					/>
				</svg>
			</div>
			<input
				id="search-input"
				class="block w-full rounded-md border-line bg-surface py-2 ps-10 pe-24 text-sm placeholder:text-ink-muted focus:border-accent focus:ring-accent"
				type="search"
				placeholder="search for tracks ..."
				bind:value={query}
			/>
			<button
				id="search-track-btn"
				aria-label="search-track-btn"
				type="submit"
				class="btn-quiet absolute end-1 top-1/2 -translate-y-1/2 rounded-md px-3 py-1 text-xs"
			>
				Search
			</button>
		</div>
	</form>

	<!-- The action bar takes the toolbar's place while Tracks are selected -->
	{#if selection.count > 0}
		<SelectionBar {selection}>
			{#snippet actions()}
				<SelectionActions {selection} {tracks} onchanged={() => void list.reload()} />
			{/snippet}
		</SelectionBar>
	{:else}
		<div class="flex flex-wrap items-center justify-between gap-3">
			<button
				id="review-toggle"
				type="button"
				aria-pressed={reviewing}
				class="hit rounded-full px-4 py-1.5 text-sm font-medium ring-1 ring-line transition-colors {reviewing
					? 'bg-accent-strong text-on-accent'
					: 'bg-surface text-ink hover:bg-accent-soft'}"
				onclick={toggleReview}
			>
				To review
			</button>
			<ViewSwitch />
		</div>
	{/if}

	{#if list.status === 'error' && tracks.length === 0}
		<p role="alert" class="rounded-md bg-danger-soft px-3 py-2 text-sm text-danger">
			The tracks could not be loaded.
		</p>
	{:else if list.status === 'ready' && tracks.length === 0 && !reviewing && shownQuery.trim() !== ''}
		<EmptyState title={`No results for "${shownQuery.trim()}"`}>
			<button type="button" class="btn-quiet" onclick={clearSearch}>Clear filters</button>
		</EmptyState>
	{:else if list.status === 'ready' && tracks.length === 0 && !reviewing}
		<EmptyState title="No tracks yet">
			<p>Upload or import audio.</p>
			<div class="mt-3 flex flex-wrap justify-center gap-2">
				{#if session.account}
					<a href={resolve('/tracks/upload')} class="btn-accent">Upload</a>
					<a href={resolve('/tracks/upload#import-heading')} class="btn-quiet">Import</a>
				{:else}
					<!-- Served by the server, not the SPA router: it lists the login providers -->
					<a href="/login" rel="external" class="btn-quiet">Log in</a>
				{/if}
			</div>
		</EmptyState>
	{:else if list.status !== 'loading' || tracks.length > 0}
		<TrackList
			{tracks}
			review={reviewing}
			{selection}
			onupdated={replaceTrack}
			ondeleted={removeTrack}
			ontagclick={searchTag}
		/>
		<InfiniteScroll {list} label="tracks" />
	{/if}
</section>
