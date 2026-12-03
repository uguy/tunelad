<script lang="ts">
	import Popover from './Popover.svelte';

	let opened = $state(0);
	let escapes = $state(0);
</script>

<svelte:window
	onkeydown={(event) => event.key === 'Escape' && !event.defaultPrevented && escapes++}
/>

<Popover label="Add to album" onopen={() => opened++}>
	{#snippet children(close)}
		<label>Search <input /></label>
		<button type="button" onclick={() => close()}>Done</button>
	{/snippet}
</Popover>
<p>outside</p>
<p data-testid="opened">{opened}</p>
<p data-testid="escapes">{escapes}</p>
