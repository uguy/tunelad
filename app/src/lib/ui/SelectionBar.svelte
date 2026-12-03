<script lang="ts">
	import type { Snippet } from 'svelte';
	import Icon from '../Icon.svelte';
	import type { Selection } from '../selection.svelte.js';

	let {
		selection,
		actions
	}: {
		selection: Selection;
		/** The actions on the selection, between the count and the clear control. */
		actions?: Snippet;
	} = $props();

	function onkeydown(event: KeyboardEvent) {
		if (event.key !== 'Escape' || event.defaultPrevented) return;
		// An open menu or dialog takes its own Escape
		if (event.target instanceof Element && event.target.closest('[role="menu"], dialog')) return;
		selection.clear();
	}
</script>

<svelte:window {onkeydown} />

<div
	role="region"
	aria-label="Selection"
	class="flex flex-wrap items-center gap-3 rounded-md bg-accent-soft px-4 py-2 ring-1 ring-accent"
>
	<p class="font-semibold" role="status">{selection.count} selected</p>
	{#if actions}
		<div class="flex flex-wrap items-center gap-2">{@render actions()}</div>
	{/if}
	<button
		type="button"
		class="hit ml-auto gap-1 rounded-full px-3 text-sm font-medium text-ink-muted hover:text-ink"
		onclick={() => selection.clear()}
	>
		Clear selection
		<Icon name="close" class="h-4 w-4" />
	</button>
</div>
