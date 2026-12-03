<script lang="ts">
	/**
	 * Where an Artist's bio comes from: a Wikipedia extract is credited with its licence and a link to the article, a
	 * generated one says so, a declared one (or none) carries no mark.
	 */
	let {
		source,
		url,
		class: classes = ''
	}: { source?: string | null; url?: string | null; class?: string } = $props();
</script>

{#if source === 'wikipedia'}
	<p class="text-xs text-ink-muted {classes}" data-testid="bio-mark">
		{#if url}
			<!-- eslint-disable svelte/no-navigation-without-resolve -- the Wikipedia article -->
			<a href={url} rel="noopener noreferrer" target="_blank" class="underline hover:text-ink">
				From Wikipedia (CC BY-SA)
			</a>
			<!-- eslint-enable svelte/no-navigation-without-resolve -->
		{:else}
			From Wikipedia (CC BY-SA)
		{/if}
	</p>
{:else if source === 'generated'}
	<p class="text-xs text-ink-muted {classes}" data-testid="bio-mark">Generated from the details</p>
{/if}
