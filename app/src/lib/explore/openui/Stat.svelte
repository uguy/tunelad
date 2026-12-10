<script module lang="ts">
	import { z } from 'zod/v4';

	export const schema = z.object({
		label: z.string(),
		value: z.union([z.string(), z.number()]),
		hint: z.string().optional()
	});
</script>

<script lang="ts">
	import type { ComponentRenderProps } from '@openuidev/svelte-lang';
	import { figure } from './helpers.js';

	let { props }: ComponentRenderProps<typeof schema> = $props();
</script>

<div class="card flex min-w-40 flex-col gap-1 p-4">
	<p class="text-sm font-medium text-ink-muted">{props.label}</p>
	<p class="text-3xl font-bold tracking-tight text-ink tabular-nums">{figure(props.value)}</p>
	{#if props.hint}<p class="text-xs text-ink-muted">{props.hint}</p>{/if}
</div>
