<script lang="ts">
	import type { PagedList } from '../paging.svelte.js';

	let {
		list,
		label = 'items'
	}: {
		list: PagedList<unknown>;
		/** What the list holds, in the plural: it names the button and the announcements. */
		label?: string;
	} = $props();

	let sentinel = $state<HTMLElement>();

	// Loads the next page when the end of the list is about to scroll into view. The button stays for keyboards,
	// screen readers and browsers without IntersectionObserver.
	$effect(() => {
		if (!sentinel || typeof IntersectionObserver === 'undefined') return;
		const observer = new IntersectionObserver(
			(entries) => {
				// after a failure only the button retries, or a broken server would be asked again at every scroll
				if (list.status !== 'error' && entries.some((entry) => entry.isIntersecting))
					void list.loadMore();
			},
			{ rootMargin: '300px' }
		);
		observer.observe(sentinel);
		return () => observer.disconnect();
	});

	// A page that does not fill the viewport never scrolls: keep loading until it does, or until the list ends.
	$effect(() => {
		// read to rerun after every page
		void list.items;
		if (!sentinel || list.busy || !list.hasMore || list.status === 'error') return;
		if (typeof IntersectionObserver === 'undefined') return;
		const top = sentinel.getBoundingClientRect().top;
		if (top < window.innerHeight + 300) void list.loadMore();
	});
</script>

{#if list.hasMore}
	<div bind:this={sentinel} class="flex flex-col items-center gap-2" data-testid="more">
		{#if list.status === 'error'}
			<p role="alert" class="rounded-md bg-danger-soft px-3 py-2 text-sm text-danger">
				More {label} could not be loaded.
			</p>
		{/if}
		<button
			type="button"
			class="btn-quiet"
			disabled={list.busy}
			onclick={() => void list.loadMore()}
		>
			{list.busy ? `Loading ${label}…` : `Load more ${label}`}
		</button>
	</div>
{/if}
<p class="sr-only" role="status">{list.busy && list.items.length > 0 ? `Loading ${label}` : ''}</p>
