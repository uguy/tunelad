<script lang="ts">
	import { artworkGradient } from '#lib/artwork.js';
	import type { Album } from '#lib/albums.svelte.js';

	interface Props {
		album: Pick<Album, 'id' | 'coverUrl'>;
		/** What the picture shows, for the pages that name the album elsewhere in prose; empty when its title is next to it. */
		alt?: string;
		class?: string;
	}

	let { album, alt = '', class: className = '' }: Props = $props();
</script>

<!-- The cover, or the generated gradient the Album always gets from its id when it has none -->
<div
	class="aspect-square overflow-hidden rounded-md bg-nested {className}"
	style:background-image={album.coverUrl ? undefined : artworkGradient(album.id)}
	data-testid="album-cover"
>
	{#if album.coverUrl}
		<img src={album.coverUrl} {alt} class="h-full w-full object-cover" loading="lazy" />
	{/if}
</div>
