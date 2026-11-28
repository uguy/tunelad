<script lang="ts">
	import { resolve } from '$app/paths';
	import { onMount } from 'svelte';
	import { session } from '#lib/session.svelte.js';
	import { live } from '#lib/live.svelte.js';
	import { refreshOnLive } from '#lib/liveRefresh.js';
	import { PagedList } from '#lib/paging.svelte.js';
	import InfiniteScroll from '#lib/ui/InfiniteScroll.svelte';
	import SetService from './Sets.js';

	const service = new SetService();

	const list = new PagedList((after) => service.findAll('', after));

	onMount(() => void list.reset());

	// Sets created elsewhere, and what was missed while the live connection was down
	onMount(() => refreshOnLive(live, ['set.changed'], () => void list.reload()));
</script>

<svelte:head>
	<title>Tune Lad - Sets</title>
</svelte:head>

<section class="mx-auto flex w-full max-w-3xl flex-col gap-6">
	<div class="flex items-center justify-between gap-3">
		<h1 class="text-3xl font-bold tracking-tight">Sets</h1>
		{#if session.account}
			<a href={resolve('/sets/new')} class="btn-accent">Build a set</a>
		{/if}
	</div>

	{#if list.status === 'error' && list.items.length === 0}
		<p role="alert" class="rounded-md bg-danger-soft px-3 py-2 text-sm text-danger">
			The sets could not be loaded.
		</p>
	{:else if list.status === 'ready' && list.items.length === 0}
		<p class="card p-6 text-ink-muted">No sets yet.</p>
	{:else}
		<ul class="card divide-y divide-line" aria-label="sets">
			{#each list.items as set (set.id)}
				<li class="relative px-4 py-3 hover:bg-surface-muted">
					<!-- The whole row opens the set; the tune links sit above it, as anchors cannot nest. -->
					<a
						href={resolve('/sets/[id]', { id: set.id })}
						class="absolute inset-0"
						aria-label="open the set {set.tunes.map((tune) => tune.name).join(', ')}"
					></a>
					<ol class="flex flex-wrap gap-x-2 font-medium" data-testid="set-tunes">
						{#each set.tunes as tune, i (i)}
							<li>
								<a href={resolve('/tunes/[id]', { id: tune.id })} class="relative hover:underline">
									{tune.name}
								</a>{i < set.tunes.length - 1 ? ' ·' : ''}
							</li>
						{/each}
					</ol>
				</li>
			{/each}
		</ul>
		<InfiniteScroll {list} label="sets" />
	{/if}
</section>
