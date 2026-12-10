<script lang="ts">
	import type { Table } from '../explore.svelte.js';
	import { cellText } from './props.js';
	import RowLink from './RowLink.svelte';

	let { title, data, columns }: { title?: string; data: Table; columns: string[] } = $props();

	/** The columns asked for that the data has, in the order asked. */
	const shown = $derived(
		columns.map((name) => data.columns.indexOf(name)).filter((index) => index >= 0)
	);
</script>

<div class="card overflow-x-auto">
	<table class="w-full text-start text-sm">
		{#if title}<caption class="px-4 pt-3 text-start font-semibold">{title}</caption>{/if}
		<thead>
			<tr class="border-b border-line text-xs tracking-wide text-ink-muted uppercase">
				{#each shown as index (index)}
					<th scope="col" class="px-4 py-2 text-start font-medium">{data.columns[index]}</th>
				{/each}
			</tr>
		</thead>
		<tbody>
			{#each data.rows as row, r (r)}
				<tr class="border-b border-line last:border-0">
					{#each shown as index, c (index)}
						<td class="px-4 py-2 tabular-nums">
							{#if c === 0}
								<RowLink href={row.href}>{cellText(row.cells[index])}</RowLink>
							{:else}
								{cellText(row.cells[index])}
							{/if}
						</td>
					{/each}
				</tr>
			{/each}
			{#if data.rows.length === 0}
				<tr>
					<td colspan={Math.max(shown.length, 1)} class="px-4 py-3 text-ink-muted">Nothing yet.</td>
				</tr>
			{/if}
		</tbody>
	</table>
</div>
