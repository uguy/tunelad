<script lang="ts">
	let { text, level }: { text: string; level: number } = $props();
</script>

<!-- The page's own title is the h1: a Dashboard's headings start below it -->
{#if level === 1}
	<h2 class="text-2xl font-bold tracking-tight text-balance">{text}</h2>
{:else if level === 2}
	<h3 class="text-xl font-semibold tracking-tight text-balance">{text}</h3>
{:else}
	<h4 class="text-lg font-semibold text-balance">{text}</h4>
{/if}
