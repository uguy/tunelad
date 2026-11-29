<script lang="ts">
	import Menu from './Menu.svelte';

	let { chevron = true }: { chevron?: boolean } = $props();
</script>

<p>outside</p>
<Menu label="Open" {chevron}>
	{#snippet trigger()}<span class="sr-only">Open</span>{/snippet}
	<button type="button" role="menuitem">First</button>
	<button type="button" role="menuitem">Second</button>
</Menu>
