<script module lang="ts">
	import { z } from 'zod/v4';

	export const schema = z.object({ text: z.string() });
</script>

<script lang="ts">
	import type { ComponentRenderProps } from '@openuidev/svelte-lang';

	let { props }: ComponentRenderProps<typeof schema> = $props();
</script>

<!-- Plain text only: a program is untrusted, so nothing here is parsed as markdown or HTML -->
<p class="text-pretty">{props.text}</p>
