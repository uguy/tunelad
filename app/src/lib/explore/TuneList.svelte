<script lang="ts">
	import type { Table } from '../explore.svelte.js';
	import { cellText } from './props.js';
	import RowLink from './RowLink.svelte';

	let { data }: { data: Table } = $props();
</script>

<ul class="card divide-y divide-line">
	{#each data.rows as row, i (i)}
		<li class="flex flex-wrap items-baseline gap-x-3 px-4 py-2">
			<RowLink href={row.href}>{cellText(row.cells[0])}</RowLink>
			{#if row.cells.length > 1}
				<span class="text-sm text-ink-muted">
					{row.cells.slice(1).map(cellText).join(' · ')}
				</span>
			{/if}
		</li>
	{/each}
</ul>
