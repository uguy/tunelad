<script lang="ts">
	import { resolve } from '$app/paths';
	import TrackList from '../component/TrackList.svelte';
	import TrackService from '../Tracks.js';
	import EmptyState from '#lib/ui/EmptyState.svelte';
	import InfiniteScroll from '#lib/ui/InfiniteScroll.svelte';
	import SelectionBar from '#lib/ui/SelectionBar.svelte';
	import { Selection } from '#lib/selection.svelte.js';
	import SelectionActions from '../component/SelectionActions.svelte';
	import PageHeader from '#lib/ui/PageHeader.svelte';
	import { countLabel } from '#lib/ui/lists.js';
	import { favourites } from '#lib/favourites.svelte.js';
	import { PagedList } from '#lib/paging.svelte.js';
	import { session } from '#lib/session.svelte.js';

	const service = new TrackService();
	const selection = new Selection();
	const list = new PagedList((after) => service.findFavourites(after));

	// The tracks are read once it is known who is logged in, and again whenever the favourites change (this tab's
	// hearts, other tabs, live updates): the loaded pages are read again and the list keeps its place.
	let seen = -1;
	$effect(() => {
		if (!session.account) return;
		const version = favourites.version;
		if (version === seen) return;
		const first = seen === -1;
		seen = version;
		void (first ? list.reset() : list.reload());
	});

	// A heart cleared here takes the track off the list at once, before the server has answered
	const shown = $derived(
		favourites.loaded ? list.items.filter((t) => favourites.has(t.id)) : list.items
	);
</script>

<svelte:head>
	<title>Tune Lad - Favourites</title>
</svelte:head>

<section class="flex flex-col gap-4">
	<PageHeader
		title="Favourites"
		count={session.account && list.status === 'ready' && shown.length > 0
			? countLabel(shown.length, list.hasMore, 'track', 'tracks')
			: undefined}
	/>

	{#if !session.loaded}
		<!-- Who is logged in is not known yet -->
	{:else if !session.account}
		<EmptyState title="Log in to see your favourites">
			Favourites belong to your account.
			<!-- Served by the server, not the SPA router: it lists the login providers -->
			<a href="/login" rel="external" class="btn-accent mt-4">Log in</a>
		</EmptyState>
	{:else if list.status === 'error' && shown.length === 0}
		<p role="alert" class="rounded-md bg-danger-soft px-3 py-2 text-sm text-danger">
			The favourites could not be loaded.
		</p>
	{:else if list.status === 'ready' && shown.length === 0 && !list.hasMore}
		<EmptyState title="No favourites yet">
			Mark a track with the heart and it shows up here.
			<a href={resolve('/tracks')} class="btn-accent mt-4">Browse tracks</a>
		</EmptyState>
	{:else if list.status !== 'loading' || shown.length > 0}
		{#if selection.count > 0}
			<SelectionBar {selection}>
				{#snippet actions()}
					<SelectionActions {selection} tracks={shown} onchanged={() => void list.reload()} />
				{/snippet}
			</SelectionBar>
		{/if}
		<TrackList tracks={shown} {selection} />
		<InfiniteScroll {list} label="favourites" />
	{/if}
</section>
