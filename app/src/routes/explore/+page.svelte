<script lang="ts">
	import { resolve } from '$app/paths';
	import { page } from '$app/state';
	import { onMount, untrack } from 'svelte';
	import { explore, type Dashboard, type DashboardSummary } from '#lib/explore.svelte.js';
	import { library } from '#lib/explore/openui/library.js';
	import { Renderer, type OpenUIError } from '@openuidev/svelte-lang';
	import { assistant } from '#lib/assistant.svelte.js';
	import ChatPanel from '#lib/explore/ChatPanel.svelte';
	import { live } from '#lib/live.svelte.js';
	import { refreshOnLive } from '#lib/liveRefresh.js';
	import EmptyState from '#lib/ui/EmptyState.svelte';
	import Drawer from '#lib/ui/Drawer.svelte';
	import PageHeader from '#lib/ui/PageHeader.svelte';

	let dashboards = $state<DashboardSummary[]>([]);
	let listStatus = $state<'loading' | 'ready' | 'error'>('loading');
	let current = $state<Dashboard | null>(null);
	let status = $state<'loading' | 'ready' | 'missing' | 'error'>('loading');

	/** The Dashboard in the address (`?d=`), or the first one. */
	const selectedId = $derived(page.url.searchParams.get('d') ?? dashboards[0]?.id);

	let loads = 0;

	/** Reads through the session; the queries of the open Dashboard run again whenever the Renderer is mounted. */
	const toolProvider = explore.toolProvider();

	/** Changing it mounts a fresh Renderer, which runs the queries again: a retry and a live refresh. */
	let run = $state(0);
	let problems = $state<OpenUIError[]>([]);

	const failures = $derived(problems.filter((e) => e.severity !== 'warning'));
	const queryFailure = $derived(
		failures.find((e) => e.source === 'query' || e.source === 'mutation')
	);

	function onError(errors: OpenUIError[]) {
		problems = errors;
	}

	// A Dashboard has no assistant, so every action of its program is ignored.
	function onAction() {}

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
			// the program is the same until the server changes it: keep the mounted page when it is
			if (found?.program !== current?.program || found?.id !== current?.id) problems = [];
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
			if (selectedId) {
				run++;
				problems = [];
				void load(selectedId);
			}
		})
	);

	const examples = [
		'Which Dance type has the most Tunes?',
		'Which Artists have the most Tracks?',
		'What is a slip jig?'
	];

	/** Wide enough to dock the panel beside the Dashboards (Tailwind's `lg`). */
	let docked = $state(false);
	let open = $state(false);
	let askButton: HTMLButtonElement | undefined = $state();

	onMount(() => {
		void assistant.probe();
		const media = window.matchMedia('(min-width: 1024px)');
		docked = media.matches;
		const change = (event: MediaQueryListEvent) => (docked = event.matches);
		media.addEventListener('change', change);
		return () => {
			media.removeEventListener('change', change);
			assistant.clear();
		};
	});

	function closeDocked() {
		open = false;
		askButton?.focus();
	}

	const href = (id: string) => `${resolve('/explore')}?d=${encodeURIComponent(id)}`;
</script>

<svelte:head>
	<title>Tune Lad - Explore</title>
</svelte:head>

<div class="flex w-full flex-col gap-6 lg:flex-row lg:items-start">
	<section class="flex min-w-0 flex-1 flex-col gap-6">
		<PageHeader title="Explore">
			{#snippet actions()}
				{#if assistant.available}
					<button
						type="button"
						bind:this={askButton}
						class="btn-accent"
						aria-expanded={open}
						onclick={() => (open = !open)}
					>
						Ask
					</button>
				{/if}
			{/snippet}
		</PageHeader>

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
					{#if failures.length > 0}
						<div
							role="alert"
							class="mb-4 flex flex-wrap items-center gap-3 rounded-md bg-danger-soft px-3 py-2 text-sm text-danger"
						>
							{#if queryFailure}
								<span>The figures could not be loaded: {queryFailure.message}</span>
								<button
									type="button"
									class="hit rounded-md bg-accent-strong px-3 py-1 font-medium text-on-accent"
									onclick={() => (run++, (problems = []))}
								>
									Retry
								</button>
							{:else}
								<span>This dashboard cannot be shown.</span>
							{/if}
						</div>
					{/if}
					{#key `${current.id}:${run}`}
						<article aria-label={current.title}>
							<Renderer
								response={current.program}
								{library}
								{toolProvider}
								isStreaming={false}
								{onError}
								{onAction}
							/>
						</article>
					{/key}
				{/if}
			</div>
		{/if}
	</section>

	{#if assistant.available && open && docked}
		<aside
			aria-label="Assistant"
			class="card flex h-[min(40rem,calc(100dvh-2rem))] w-full flex-col gap-3 p-4 lg:sticky lg:top-4 lg:w-96 lg:shrink-0"
		>
			<div class="flex items-center justify-between gap-3">
				<h2 class="text-lg font-semibold">Assistant</h2>
				<button type="button" class="btn-quiet" onclick={closeDocked}>Close</button>
			</div>
			<div class="min-h-0 flex-1">
				<ChatPanel {toolProvider} {examples} />
			</div>
		</aside>
	{/if}
</div>

{#if assistant.available && !docked}
	<Drawer bind:open title="Assistant">
		<ChatPanel {toolProvider} {examples} />
	</Drawer>
{/if}
