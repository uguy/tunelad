<script lang="ts">
	import type { Table } from '../explore.svelte.js';
	import { cellText } from './props.js';
	import RowLink from './RowLink.svelte';

	let { data }: { data: Table } = $props();
</script>

<ul class="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
	{#each data.rows as row, i (i)}
		<li class="card flex flex-col gap-1 p-4">
			<RowLink href={row.href}>{cellText(row.cells[0])}</RowLink>
			{#each row.cells.slice(1) as cell, j (j)}
				<span class="text-sm text-ink-muted">{cellText(cell)}</span>
			{/each}
		</li>
	{/each}
</ul>
