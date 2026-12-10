<script module lang="ts">
	import { z } from 'zod/v4';

	export const schema = z.object({
		columns: z.array(z.string()),
		rows: z.array(z.array(z.union([z.string(), z.number()]))),
		caption: z.string().optional(),
		hrefs: z.array(z.string()).optional()
	});
</script>

<script lang="ts">
	import type { ComponentRenderProps } from '@openuidev/svelte-lang';
	import { figure, safeHref } from './helpers.js';

	let { props }: ComponentRenderProps<typeof schema> = $props();
</script>

<div class="card overflow-x-auto">
	<table class="w-full text-start text-sm">
		{#if props.caption}
			<caption class="px-4 pt-3 text-start font-semibold">{props.caption}</caption>
		{/if}
		<thead>
			<tr class="border-b border-line text-xs tracking-wide text-ink-muted uppercase">
				{#each props.columns ?? [] as column, c (c)}
					<th scope="col" class="px-4 py-2 text-start font-medium">{column}</th>
				{/each}
			</tr>
		</thead>
		<tbody>
			{#each props.rows ?? [] as row, r (r)}
				{@const href = safeHref(props.hrefs?.[r])}
				<tr class="border-b border-line last:border-0">
					{#each row ?? [] as cell, c (c)}
						<td class="px-4 py-2 tabular-nums">
							{#if c === 0 && href}
								<!-- safeHref kept only a path of this app -->
								<!-- eslint-disable-next-line svelte/no-navigation-without-resolve -->
								<a {href} class="font-medium text-accent-ink underline-offset-2 hover:underline">
									{figure(cell)}
								</a>
							{:else}
								{figure(cell)}
							{/if}
						</td>
					{/each}
				</tr>
			{/each}
		</tbody>
	</table>
</div>
