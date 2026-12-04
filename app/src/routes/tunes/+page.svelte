<script lang="ts">
	import { resolve } from '$app/paths';
	import { onMount, untrack } from 'svelte';
	import { session } from '#lib/session.svelte.js';
	import { live } from '#lib/live.svelte.js';
	import { refreshOnLive } from '#lib/liveRefresh.js';
	import { PagedList } from '#lib/paging.svelte.js';
	import { TrackCounts } from '#lib/trackCounts.svelte.js';
	import { abcPlayer } from '#lib/abcPlayer.svelte.js';
	import { pageSearch } from '#lib/pageSearch.svelte.js';
	import { viewMode } from '#lib/viewMode.svelte.js';
	import EmptyState from '#lib/ui/EmptyState.svelte';
	import InfiniteScroll from '#lib/ui/InfiniteScroll.svelte';
	import ViewSwitch from '#lib/ui/ViewSwitch.svelte';
	import PageHeader from '#lib/ui/PageHeader.svelte';
	import { pill, countLabel } from '#lib/ui/lists.js';
	import DumpImport from './DumpImport.svelte';
	import TuneRow from './TuneRow.svelte';
	import TuneService from './Tunes.js';

	const service = new TuneService();

	let danceTypes = $state.raw<string[]>([]);
	let danceType = $state('');
	// Typed in the header
	const text = $derived(pageSearch.text);
	const list = new PagedList((after) => service.findAll(danceType, text, after));

	const heard = new TrackCounts((ids) => service.trackCounts(ids));
	// The numbers of Tracks of the tunes on screen: one call for each page that loads
	$effect(() => {
		const ids = list.items.map((tune) => tune.id);
		untrack(() => void heard.load(ids));
	});

	onMount(async () => {
		danceTypes = await service.danceTypes();
		await list.reset();
	});

	// Tunes created or imported elsewhere, and what was missed while the live connection was down
	onMount(() =>
		refreshOnLive(live, ['tune.changed'], () => {
			heard.invalidate();
			void list.reload();
		})
	);

	// The list follows the header's field as it is typed
	let searched = pageSearch.text;
	$effect(() => {
		if (pageSearch.text === searched) return;
		searched = pageSearch.text;
		untrack(() => void list.reset());
	});
	onMount(() => () => (pageSearch.text = ''));

	// A tune left playing when the page goes is silenced: the sound is the page's
	onMount(() => () => abcPlayer.stop());

	const compact = $derived(viewMode.compact);
	const showCount = $derived(heard.any);
	const filtering = $derived(text.trim() !== '' || danceType !== '');
	/** The grid of the header and of every Compact row. */
	const columns = $derived(
		`2.5rem minmax(0,3fr) minmax(0,1fr) minmax(0,1fr)${showCount ? ' 5rem' : ''}`
	);

	function clearFilters() {
		pageSearch.text = '';
		danceType = '';
		void list.reset();
	}
</script>

<svelte:head>
	<title>Tune Lad - Tunes</title>
</svelte:head>

<section class="flex w-full flex-col gap-4">
	<PageHeader
		title="Tunes"
		count={list.status === 'ready' && list.items.length > 0
			? countLabel(list.items.length, list.hasMore, 'tune', 'tunes')
			: undefined}
	>
		{#snippet actions()}
			{#if session.account}
				<a href={resolve('/tunes/new')} class="btn-quiet">Add a tune</a>
			{/if}
		{/snippet}
	</PageHeader>

	{#if session.account?.admin}
		<DumpImport ondone={() => list.reset()} />
	{/if}

	<div class="flex flex-wrap items-center gap-x-3 gap-y-2">
		<form
			class="flex min-w-0 flex-1 flex-wrap items-center gap-2"
			role="search"
			aria-label="filter tunes"
			onsubmit={(e) => {
				e.preventDefault();
				void list.reset();
			}}
		>
			<label class="sr-only" for="tune-dance-type">Dance type</label>
			<select
				id="tune-dance-type"
				class={pill}
				name="danceType"
				bind:value={danceType}
				onchange={() => void list.reset()}
			>
				<option value="">All dance types</option>
				{#each danceTypes as type (type)}
					<option value={type}>{type}</option>
				{/each}
			</select>
		</form>
		<ViewSwitch />
	</div>

	{#if list.status === 'error' && list.items.length === 0}
		<p role="alert" class="rounded-md bg-danger-soft px-3 py-2 text-sm text-danger">
			The tunes could not be loaded.
		</p>
	{:else if list.status === 'ready' && list.items.length === 0}
		{#if filtering}
			<EmptyState title={text.trim() ? `No results for "${text.trim()}"` : 'No tunes of this type'}>
				<button type="button" class="btn-quiet" onclick={clearFilters}>Clear filters</button>
			</EmptyState>
		{:else}
			<EmptyState title="No tunes yet">
				{#if session.account}
					<a href={resolve('/tunes/new')} class="font-medium text-accent-ink underline">
						Add a tune
					</a>
				{:else}
					Log in to add a tune.
				{/if}
			</EmptyState>
		{/if}
	{:else}
		<div class="flex w-full flex-col" style:--cols={columns}>
			{#if compact}
				<div
					aria-hidden="true"
					class="mb-1 grid items-center gap-x-3 border-b border-line px-2 py-2 text-xs font-medium tracking-wide text-ink-muted uppercase [grid-template-columns:var(--cols)]"
				>
					<span></span>
					<span>Name</span>
					<span>Dance type</span>
					<span>Key</span>
					{#if showCount}<span>Tracks</span>{/if}
				</div>
			{/if}
			<ul
				aria-label="tunes"
				class={compact
					? undefined
					: 'grid grid-cols-2 gap-x-2 gap-y-4 sm:grid-cols-3 md:grid-cols-4 xl:grid-cols-5 2xl:grid-cols-6'}
			>
				{#each list.items as tune (tune.id)}
					<TuneRow {tune} {compact} {showCount} count={heard.counts[tune.id]} />
				{/each}
			</ul>
		</div>
		<InfiniteScroll {list} label="tunes" />
	{/if}
</section>
