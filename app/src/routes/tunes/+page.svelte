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
	import DumpImport from './DumpImport.svelte';
	import TuneRow from './TuneRow.svelte';
	import TuneService from './Tunes.js';

	const service = new TuneService();

	let danceTypes = $state.raw<string[]>([]);
	let danceType = $state('');
	let text = $state('');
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
		text = '';
		danceType = '';
		void list.reset();
	}

	const inputClass =
		'mt-1 block w-full rounded-md border-line text-sm focus:border-accent focus:ring-accent';
</script>

<svelte:head>
	<title>Tune Lad - Tunes</title>
</svelte:head>

<section class="mx-auto flex w-full max-w-5xl flex-col gap-6">
	<div class="flex items-center justify-between gap-3">
		<h1 class="text-3xl font-bold tracking-tight">Tunes</h1>
		{#if session.account}
			<a href={resolve('/tunes/new')} class="btn-accent">Add a tune</a>
		{/if}
	</div>

	{#if session.account?.admin}
		<DumpImport ondone={() => list.reset()} />
	{/if}

	<form
		class="grid gap-4 sm:grid-cols-2"
		role="search"
		aria-label="filter tunes"
		onsubmit={(e) => {
			e.preventDefault();
			void list.reset();
		}}
	>
		<label class="block text-sm font-medium">
			Search
			<input
				class={inputClass}
				type="search"
				name="q"
				bind:value={text}
				oninput={() => void list.reset()}
			/>
		</label>
		<label class="block text-sm font-medium">
			Dance type
			<select
				class={inputClass}
				name="danceType"
				bind:value={danceType}
				onchange={() => void list.reset()}
			>
				<option value="">All</option>
				{#each danceTypes as type (type)}
					<option value={type}>{type}</option>
				{/each}
			</select>
		</label>
	</form>

	<div class="flex justify-end"><ViewSwitch /></div>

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
			<ul aria-label="tunes">
				{#each list.items as tune (tune.id)}
					<TuneRow {tune} {compact} {showCount} count={heard.counts[tune.id]} />
				{/each}
			</ul>
		</div>
		<InfiniteScroll {list} label="tunes" />
	{/if}
</section>
