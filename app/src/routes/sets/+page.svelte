<script lang="ts">
	import { resolve } from '$app/paths';
	import { onMount, untrack } from 'svelte';
	import { session } from '#lib/session.svelte.js';
	import { live } from '#lib/live.svelte.js';
	import { refreshOnLive } from '#lib/liveRefresh.js';
	import { PagedList } from '#lib/paging.svelte.js';
	import { TrackCounts } from '#lib/trackCounts.svelte.js';
	import { abcPlayer } from '#lib/abcPlayer.svelte.js';
	import { viewMode } from '#lib/viewMode.svelte.js';
	import EmptyState from '#lib/ui/EmptyState.svelte';
	import InfiniteScroll from '#lib/ui/InfiniteScroll.svelte';
	import ViewSwitch from '#lib/ui/ViewSwitch.svelte';
	import PageHeader from '#lib/ui/PageHeader.svelte';
	import { countLabel } from '#lib/ui/lists.js';
	import SetRow from './SetRow.svelte';
	import SetService from './Sets.js';

	const service = new SetService();

	const list = new PagedList((after) => service.findAll('', after));

	const heard = new TrackCounts((ids) => service.trackCounts(ids));
	// The numbers of Tracks of the sets on screen: one call for each page that loads
	$effect(() => {
		const ids = list.items.map((set) => set.id);
		untrack(() => void heard.load(ids));
	});

	onMount(() => void list.reset());

	// A set left playing when the page goes is silenced: the sound is the page's
	onMount(() => () => abcPlayer.stop());

	const compact = $derived(viewMode.compact);
	const showCount = $derived(heard.any);
	/** The grid of the header and of every Compact row. */
	const columns = $derived(`2.5rem minmax(0,3fr) minmax(0,1fr)${showCount ? ' 5rem' : ''}`);

	// Sets created elsewhere, and what was missed while the live connection was down
	onMount(() =>
		refreshOnLive(live, ['set.changed'], () => {
			heard.invalidate();
			void list.reload();
		})
	);
</script>

<svelte:head>
	<title>Tune Lad - Sets</title>
</svelte:head>

<section class="flex w-full flex-col gap-4">
	<PageHeader
		title="Sets"
		count={list.status === 'ready' && list.items.length > 0
			? countLabel(list.items.length, list.hasMore, 'set', 'sets')
			: undefined}
	>
		{#snippet actions()}
			{#if session.account}
				<a href={resolve('/sets/new')} class="btn-quiet">Build a set</a>
			{/if}
		{/snippet}
	</PageHeader>

	<div class="flex justify-end"><ViewSwitch /></div>

	{#if list.status === 'error' && list.items.length === 0}
		<p role="alert" class="rounded-md bg-danger-soft px-3 py-2 text-sm text-danger">
			The sets could not be loaded.
		</p>
	{:else if list.status === 'ready' && list.items.length === 0}
		<EmptyState title="No sets yet">
			{#if session.account}
				<a href={resolve('/sets/new')} class="font-medium text-accent-ink underline">Build a set</a>
			{:else}
				Log in to build a set.
			{/if}
		</EmptyState>
	{:else}
		<div class="flex w-full flex-col" style:--cols={columns}>
			{#if compact}
				<div
					aria-hidden="true"
					class="mb-1 grid items-center gap-x-3 border-b border-line px-2 py-2 text-xs font-medium tracking-wide text-ink-muted uppercase [grid-template-columns:var(--cols)]"
				>
					<span></span>
					<span>Tunes</span>
					<span>Dance types</span>
					{#if showCount}<span>Tracks</span>{/if}
				</div>
			{/if}
			<ul
				aria-label="sets"
				class={compact
					? undefined
					: 'grid grid-cols-2 gap-x-2 gap-y-4 sm:grid-cols-3 md:grid-cols-4 xl:grid-cols-5 2xl:grid-cols-6'}
			>
				{#each list.items as set (set.id)}
					<SetRow {set} {compact} {showCount} count={heard.counts[set.id]} />
				{/each}
			</ul>
		</div>
		<InfiniteScroll {list} label="sets" />
	{/if}
</section>
