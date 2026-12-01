<script lang="ts">
	import type { Snippet } from 'svelte';
	import Dialog from './Dialog.svelte';

	/** A dialog as a panel along the end edge, beside the list it edits: same behaviour as `Dialog`. */
	let {
		open = $bindable(false),
		title,
		children,
		onclose
	}: { open?: boolean; title: string; children: Snippet; onclose?: () => void } = $props();
</script>

<Dialog bind:open {title} {onclose} placement="end">
	{@render children()}
</Dialog>
