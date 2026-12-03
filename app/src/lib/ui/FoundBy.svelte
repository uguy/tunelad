<script lang="ts">
	import { foundBy } from '#lib/enrichment.js';

	/** The source of the value: only one that a source found is marked, a declared or absent one is not. */
	let { source, class: classes = '' }: { source?: string | null; class?: string } = $props();

	const label = $derived(foundBy(source));
</script>

{#if label}
	<span class="text-xs font-normal text-ink-muted {classes}" data-testid="found-by">{label}</span>
{/if}
