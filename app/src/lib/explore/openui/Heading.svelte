<script module lang="ts">
	import { z } from 'zod/v4';

	export const schema = z.object({
		text: z.string(),
		level: z.number().int().min(1).max(3).optional()
	});
</script>

<script lang="ts">
	import type { ComponentRenderProps } from '@openuidev/svelte-lang';

	let { props }: ComponentRenderProps<typeof schema> = $props();
</script>

<!-- The page's own title is the h1: a program's headings start below it -->
{#if props.level === 1}
	<h2 class="text-2xl font-bold tracking-tight text-balance">{props.text}</h2>
{:else if props.level === 3}
	<h4 class="text-lg font-semibold text-balance">{props.text}</h4>
{:else}
	<h3 class="text-xl font-semibold tracking-tight text-balance">{props.text}</h3>
{/if}
