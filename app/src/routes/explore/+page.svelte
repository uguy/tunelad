<script lang="ts">
	import { resolve } from '$app/paths';
	import { page } from '$app/state';
	import { onMount, untrack } from 'svelte';
	import { explore, type Dashboard, type DashboardSummary } from '#lib/explore.svelte.js';
	import Layout from '#lib/explore/Layout.svelte';
	import { live } from '#lib/live.svelte.js';
	import { refreshOnLive } from '#lib/liveRefresh.js';
	import EmptyState from '#lib/ui/EmptyState.svelte';
	import PageHeader from '#lib/ui/PageHeader.svelte';

	let dashboards = $state<DashboardSummary[]>([]);
	let listStatus = $state<'loading' | 'ready' | 'error'>('loading');
	let current = $state<Dashboard | null>(null);
	let status = $state<'loading' | 'ready' | 'missing' | 'error'>('loading');

	/** The Dashboard in the address (`?d=`), or the first one. */
	const selectedId = $derived(page.url.searchParams.get('d') ?? dashboards[0]?.id);

	let loads = 0;

	async function loadList() {
		try {
			dashboards = await explore.list();
			listStatus = 'ready';
		} catch {
			listStatus = 'error';
		}
	}

	/** Reads the Dashboard; the latest call wins. Figures on screen stay while a refresh is under way or fails. */
	async function load(id: string) {
		const mine = ++loads;
		try {
			const found = await explore.dashboard(id);
			if (mine !== loads) return;
			current = found;
			status = found ? 'ready' : 'missing';
		} catch {
			if (mine !== loads) return;
			if (!current || current.id !== id) status = 'error';
		}
	}

	onMount(() => void loadList());

	$effect(() => {
		const id = selectedId;
		if (!id) return;
		untrack(() => {
			if (current?.id !== id) {
				current = null;
				status = 'loading';
			}
			void load(id);
		});
	});

	// Tunes, Sets and Tracks change the figures; so does a connection that came back
	onMount(() =>
		refreshOnLive(live, ['tune.changed', 'set.changed', 'track.indexed', 'track.unindexed'], () => {
			if (selectedId) void load(selectedId);
		})
	);

	const href = (id: string) => `${resolve('/explore')}?d=${encodeURIComponent(id)}`;
</script>

<svelte:head>
	<title>Tune Lad - Explore</title>
</svelte:head>

<section class="flex w-full flex-col gap-6">
	<PageHeader title="Explore" />

	{#if listStatus === 'error'}
		<p role="alert" class="rounded-md bg-danger-soft px-3 py-2 text-sm text-danger">
			The dashboards could not be loaded.
		</p>
	{:else if listStatus === 'ready' && dashboards.length === 0}
		<EmptyState title="Nothing to explore here">
			Explore is not available, or has no dashboard yet.
		</EmptyState>
	{:else if listStatus === 'ready'}
		<nav aria-label="Dashboards">
			<ul class="flex flex-wrap gap-2">
				{#each dashboards as dashboard (dashboard.id)}
					{@const selected = dashboard.id === selectedId}
					<li>
						<!-- eslint-disable svelte/no-navigation-without-resolve -- resolved in href() -->
						<a
							href={href(dashboard.id)}
							title={dashboard.description}
							aria-current={selected ? 'page' : undefined}
							class="hit rounded-full px-4 py-1.5 text-sm font-medium {selected
								? 'bg-accent-strong text-on-accent'
								: 'bg-chip text-ink-muted hover:text-ink'}"
						>
							{dashboard.title}
						</a>
						<!-- eslint-enable svelte/no-navigation-without-resolve -->
					</li>
				{/each}
			</ul>
		</nav>

		<div aria-live="polite">
			{#if status === 'loading'}
				<p class="text-ink-muted">Loading the dashboard…</p>
			{:else if status === 'missing'}
				<p role="alert" class="rounded-md bg-danger-soft px-3 py-2 text-sm text-danger">
					There is no such dashboard.
				</p>
			{:else if status === 'error'}
				<p role="alert" class="rounded-md bg-danger-soft px-3 py-2 text-sm text-danger">
					The dashboard could not be loaded.
				</p>
			{:else if current}
				<article aria-label={current.title}>
					<Layout node={current.layout} />
				</article>
			{/if}
		</div>
	{/if}
</section>
