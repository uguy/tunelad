<script lang="ts">
	import TrackList from './component/TrackList.svelte';
	import Icon from '#lib/Icon.svelte';
	import PageHeader from '#lib/ui/PageHeader.svelte';
	import { chip, chipOn, chipOff, countLabel } from '#lib/ui/lists.js';
	import { trackSearch } from '#lib/trackSearch.svelte.js';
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
	// The search text of the tracks shown, which is not the text typed since: live updates reload with this one.
	// It is typed in the header; a search made on another page is waiting here.
	let shownQuery = $state(trackSearch.submitted);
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

	// The header's search field was submitted
	let submissions = trackSearch.submissions;
	$effect(() => {
		if (trackSearch.submissions === submissions) return;
		submissions = trackSearch.submissions;
		selection.clear();
		reviewing = false;
		shownQuery = trackSearch.submitted;
		void list.reset();
	});

	function showAll() {
		if (!reviewing) return;
		selection.clear();
		reviewing = false;
		void list.reset();
	}

	function playAll() {
		if (tracks.length) player.playFrom(tracks, 0);
	}

	/** Plays the tracks listed in a random order; the list itself keeps its order. */
	function shuffle() {
		const order = [...tracks];
		for (let i = order.length - 1; i > 0; i--) {
			const j = Math.floor(Math.random() * (i + 1));
			[order[i], order[j]] = [order[j], order[i]];
		}
		if (order.length) player.playFrom(order, 0);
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
		trackSearch.clear();
	}

	function searchTag(tag: string) {
		trackSearch.text = tag;
		trackSearch.submit();
	}
</script>

<svelte:head>
	<title>Tune Lad - Tracks</title>
</svelte:head>

<section class="flex w-full flex-col gap-4">
	<PageHeader
		title="Tracks"
		count={list.status === 'ready' && tracks.length > 0
			? countLabel(tracks.length, list.hasMore, 'recording', 'recordings')
			: undefined}
	>
		{#snippet actions()}
			{#if session.account}
				<a href={resolve('/tracks/upload')} class="btn-quiet">Upload</a>
			{:else}
				<!-- Served by the server, not the SPA router: it lists the login providers -->
				<a href="/login" rel="external" class="btn-quiet">Log in to upload</a>
			{/if}
		{/snippet}
	</PageHeader>

	<!-- The action bar takes the toolbar's place while Tracks are selected -->
	{#if selection.count > 0}
		<SelectionBar {selection}>
			{#snippet actions()}
				<SelectionActions {selection} {tracks} onchanged={() => void list.reload()} />
			{/snippet}
		</SelectionBar>
	{:else}
		<div class="flex flex-wrap items-center gap-x-3 gap-y-2">
			<button
				type="button"
				class="inline-flex size-12 shrink-0 items-center justify-center rounded-full bg-accent text-on-accent shadow-sm transition-colors hover:bg-accent-strong disabled:opacity-50"
				aria-label="Play the tracks"
				disabled={tracks.length === 0}
				onclick={playAll}
			>
				<Icon name="play" class="h-6 w-6" />
			</button>
			<button type="button" class="btn-quiet" disabled={tracks.length === 0} onclick={shuffle}>
				Shuffle
			</button>
			<div role="group" aria-label="Show" class="flex flex-wrap items-center gap-2">
				<button
					type="button"
					aria-pressed={!reviewing}
					class="{chip} {reviewing ? chipOff : chipOn}"
					onclick={showAll}
				>
					All
				</button>
				<nav aria-label="collections" class="contents">
					<a href={resolve('/tracks/favourites')} class="{chip} {chipOff} inline-flex items-center">
						Favourites
					</a>
					<a href={resolve('/tracks/playlists')} class="{chip} {chipOff} inline-flex items-center">
						Playlists
					</a>
				</nav>
				<button
					id="review-toggle"
					type="button"
					aria-pressed={reviewing}
					class="{chip} {reviewing ? chipOn : chipOff}"
					onclick={toggleReview}
				>
					To review
				</button>
			</div>
			<div class="ms-auto"><ViewSwitch /></div>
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
