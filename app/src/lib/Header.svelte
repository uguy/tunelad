<script lang="ts">
	import { resolve } from '$app/paths';
	import { page } from '$app/state';
	import { onMount, untrack } from 'svelte';
	import AccountMenu from '#lib/AccountMenu.svelte';
	import Icon from '#lib/Icon.svelte';
	import ThemeSwitch from '#lib/ThemeSwitch.svelte';
	import { session } from '#lib/session.svelte.js';
	import { explore } from '#lib/explore.svelte.js';
	import { trackSearch } from '#lib/trackSearch.svelte.js';
	import { pageSearch, searchTarget } from '#lib/pageSearch.svelte.js';
	import { goto } from '$app/navigation';

	// Who is logged in, for the account menus (desktop and mobile)
	onMount(() => {
		session.load();
	});

	// Explore is opt-in: its link shows once the server has said it is on for this account
	$effect(() => {
		if (!session.loaded) return;
		if (session.account) void explore.check();
		else untrack(() => explore.clear());
	});

	const mainLinks = [
		{ path: '/tracks', label: 'Tracks' },
		{ path: '/tunes', label: 'Tunes' },
		{ path: '/albums', label: 'Albums' },
		{ path: '/sets', label: 'Sets' },
		{ path: '/artists', label: 'Artists' }
	] as const;
	const links = $derived(
		explore.available
			? ([...mainLinks, { path: '/explore', label: 'Explore' }] as const)
			: mainLinks
	);

	/** The Tracks link also stands for the pages of the collections below it. */
	function isCurrent(path: string) {
		const here = page.url.pathname;
		return here === path || here.startsWith(`${path}/`);
	}

	const target = $derived(searchTarget(page.url.pathname));

	// What was typed for a page's list is not meant for the next page's
	let lastScope = untrack(() => target?.scope);
	$effect(() => {
		const scope = target?.scope;
		if (scope === lastScope) return;
		lastScope = scope;
		pageSearch.text = '';
	});

	const text = $derived(target?.scope === 'tracks' ? trackSearch.text : pageSearch.text);

	function typed(value: string) {
		if (target?.scope === 'tracks') trackSearch.text = value;
		else pageSearch.text = value;
	}

	function search(event: SubmitEvent) {
		event.preventDefault();
		// The other pages filter as it is typed
		if (target?.scope !== 'tracks') return;
		trackSearch.submit();
		if (page.url.pathname !== '/tracks') void goto(resolve('/tracks'));
	}

	let mobileMenuVisible = $state(false);

	// A page change closes the mobile menu
	$effect(() => {
		void page.url.pathname;
		mobileMenuVisible = false;
	});
</script>

{#snippet searchField(id: string, className: string)}
	{#if target}
		<form role="search" class={className} onsubmit={search}>
			<label for={id} class="sr-only">{target.label}</label>
			<Icon
				name="search"
				class="pointer-events-none absolute start-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-ink-muted"
			/>
			<input
				{id}
				type="search"
				placeholder={target.placeholder}
				value={text}
				oninput={(e) => typed(e.currentTarget.value)}
				class="block h-9 w-full rounded-full border-0 bg-surface text-ink ring-1 ring-line ps-10 pe-4 text-sm placeholder:text-ink-muted focus:ring-2 focus:ring-accent"
			/>
		</form>
	{/if}
{/snippet}

<header class="sticky top-0 z-50">
	<nav class="border-b border-on-header/10 bg-header shadow-md">
		<div class="mx-auto max-w-7xl px-2 sm:px-6 lg:px-8">
			<div class="relative flex h-14 items-center justify-between">
				<div class="absolute inset-y-0 left-0 flex items-center sm:hidden">
					<button
						type="button"
						class="inline-flex size-11 items-center justify-center rounded-md text-on-header/70 hover:bg-on-header/10 hover:text-on-header"
						aria-controls="mobile-menu"
						aria-expanded={mobileMenuVisible}
						onclick={() => (mobileMenuVisible = !mobileMenuVisible)}
					>
						<span class="sr-only">Open main menu</span>
						<Icon name={mobileMenuVisible ? 'close' : 'menu'} class="h-6 w-6" />
					</button>
				</div>
				<div
					class="flex flex-1 items-center justify-center sm:flex-none sm:items-stretch sm:justify-start"
				>
					<a href={resolve('/')} class="flex min-h-11 min-w-11 shrink-0 items-center gap-2">
						<img
							src="/images/icon-72x72.png"
							alt="Tune Lad"
							class="h-8 w-auto rounded"
							width="64"
							height="64"
						/>
						<span class="hidden text-lg font-bold tracking-tight text-on-header md:inline">
							Tune Lad
						</span>
					</a>
					<div class="hidden sm:ml-8 sm:flex">
						<div class="flex h-full space-x-1">
							{#each links as link (link.path)}
								{@const current = isCurrent(link.path)}
								<a
									href={resolve(link.path)}
									class="flex items-center border-b-2 px-4 text-sm font-semibold transition-colors {current
										? 'border-accent text-on-header'
										: 'border-transparent text-on-header/70 hover:text-on-header'}"
									aria-current={current ? 'page' : undefined}
								>
									{link.label}
								</a>
							{/each}
						</div>
					</div>
				</div>
				{@render searchField(
					'search-input',
					'relative mx-4 hidden max-w-md min-w-0 flex-1 sm:block'
				)}
				<div class="hidden sm:flex sm:items-center sm:gap-2">
					<ThemeSwitch />
					<AccountMenu />
				</div>
			</div>
		</div>

		<!-- Mobile menu, show/hide based on menu state. -->
		<div class={mobileMenuVisible ? 'sm:hidden' : 'hidden'} id="mobile-menu">
			<div class="space-y-1 px-2 pt-2 pb-3">
				{#if mobileMenuVisible}
					{@render searchField('search-input-mobile', 'relative mb-2')}
				{/if}
				{#each links as link (link.path)}
					{@const current = isCurrent(link.path)}
					<a
						href={resolve(link.path)}
						class="block rounded-md px-3 py-2 text-base font-medium {current
							? 'bg-on-header/10 text-on-header'
							: 'text-on-header/70 hover:bg-on-header/10 hover:text-on-header'}"
						aria-current={current ? 'page' : undefined}
					>
						{link.label}
					</a>
				{/each}
				<div class="my-2 border-t border-on-header/10"></div>
				<ThemeSwitch mobile />
				<AccountMenu mobile />
			</div>
		</div>
	</nav>
</header>
