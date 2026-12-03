<script lang="ts">
	import Dialog from './Dialog.svelte';
	import Drawer from './Drawer.svelte';

	let { drawer = false, closed = $bindable(0) }: { drawer?: boolean; closed?: number } = $props();
	let open = $state(false);
</script>

<button type="button" onclick={() => (open = true)}>Open</button>
<button type="button" onclick={() => (open = false)}>Close from outside</button>
{#if drawer}
	<Drawer bind:open title="Edit" onclose={() => closed++}>
		<input aria-label="Name" />
	</Drawer>
{:else}
	<Dialog bind:open title="Edit" onclose={() => closed++}>
		<input aria-label="Name" />
	</Dialog>
{/if}
<p data-testid="state">{open ? 'open' : 'closed'}</p>
