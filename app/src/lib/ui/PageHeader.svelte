<script lang="ts">
	import type { Snippet } from 'svelte';

	let {
		title,
		count,
		actions
	}: {
		title: string;
		/** What the list holds, said small beside the title: "5 recordings". */
		count?: string;
		/** Controls at the end of the title row: a button or a link. */
		actions?: Snippet;
	} = $props();
</script>

<div class="flex items-end justify-between gap-4">
	<div class="flex min-w-0 flex-wrap items-baseline gap-x-3">
		<h1 class="text-3xl font-bold tracking-tight text-balance">{title}</h1>
		{#if count}
			<p class="text-ink-muted" data-testid="page-count">{count}</p>
		{/if}
	</div>
	{#if actions}
		<div class="flex shrink-0 items-center gap-2">{@render actions()}</div>
	{/if}
</div>
