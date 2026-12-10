<script module lang="ts">
	import { z } from 'zod/v4';

	export const schema = z.object({
		title: z.string(),
		children: z.array(z.unknown()),
		description: z.string().optional()
	});
</script>

<script lang="ts">
	import type { ComponentRenderProps } from '@openuidev/svelte-lang';

	let { props, renderNode }: ComponentRenderProps<typeof schema> = $props();
</script>

<section class="card flex flex-col gap-3 p-4">
	<div>
		<h3 class="text-lg font-semibold text-balance">{props.title}</h3>
		{#if props.description}<p class="text-sm text-ink-muted">{props.description}</p>{/if}
	</div>
	{@render renderNode(props.children)}
</section>
