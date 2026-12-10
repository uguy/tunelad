<script module lang="ts">
	import { z } from 'zod/v4';

	export const schema = z.object({ children: z.array(z.unknown()) });
</script>

<script lang="ts">
	import type { ComponentRenderProps } from '@openuidev/svelte-lang';

	let { props, renderNode }: ComponentRenderProps<typeof schema> = $props();
</script>

<div class="flex flex-wrap items-stretch gap-3 *:min-w-0">{@render renderNode(props.children)}</div>
