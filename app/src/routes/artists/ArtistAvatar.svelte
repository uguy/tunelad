<script lang="ts">
	import { initials, type Artist } from '#lib/artists.js';

	interface Props {
		artist: Pick<Artist, 'name' | 'photoUrl'>;
		/** What the photo shows, for the pages where the name is not beside it; empty when it is. */
		alt?: string;
		class?: string;
	}

	let { artist, alt = '', class: className = '' }: Props = $props();
</script>

<!-- The photo, or the initials the Artist gets when it has none -->
<div
	class="grid shrink-0 place-items-center overflow-hidden rounded-full bg-chip font-bold text-ink-muted {className}"
	data-testid="artist-avatar"
>
	{#if artist.photoUrl}
		<img src={artist.photoUrl} {alt} class="h-full w-full object-cover" loading="lazy" />
	{:else}
		<span aria-hidden="true" data-testid="artist-initials">{initials(artist.name)}</span>
	{/if}
</div>
