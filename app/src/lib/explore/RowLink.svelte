<script lang="ts">
	import type { Snippet } from 'svelte';

	let { href, children }: { href?: string; children: Snippet } = $props();
</script>

{#if href}
	<!-- The server names a path of this app, and props.ts kept only those -->
	<!-- eslint-disable-next-line svelte/no-navigation-without-resolve -->
	<a {href} class="font-medium text-accent-ink underline-offset-2 hover:underline">
		{@render children()}
	</a>
{:else}
	{@render children()}
{/if}
