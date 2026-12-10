<script module lang="ts">
	import { z } from 'zod/v4';

	export const schema = z.object({
		children: z.array(z.unknown()),
		gap: z.enum(['sm', 'md', 'lg']).optional()
	});
</script>

<script lang="ts">
	import type { ComponentRenderProps } from '@openuidev/svelte-lang';

	let { props, renderNode }: ComponentRenderProps<typeof schema> = $props();

	const gaps = { sm: 'gap-2', md: 'gap-4', lg: 'gap-6' };
</script>

<div class="flex flex-col {gaps[props.gap ?? 'md']}">{@render renderNode(props.children)}</div>
