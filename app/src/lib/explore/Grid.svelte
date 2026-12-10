<script lang="ts">
	import type { Snippet } from 'svelte';

	let { columns, children }: { columns: number; children: Snippet } = $props();

	// Whole class names, so that Tailwind finds them
	const widths: Record<number, string> = {
		1: 'grid-cols-1',
		2: 'grid-cols-1 sm:grid-cols-2',
		3: 'grid-cols-1 sm:grid-cols-2 lg:grid-cols-3',
		4: 'grid-cols-1 sm:grid-cols-2 lg:grid-cols-4'
	};
</script>

<div class="grid gap-4 {widths[columns] ?? widths[1]}">{@render children()}</div>
