<script lang="ts">
	import { artworkInitials } from '#lib/artwork.js';
	import type { Album } from '#lib/albums.svelte.js';

	interface Props {
		album: Pick<Album, 'coverUrl'> & { title?: string };
		/** What the picture shows, for the pages that name the album elsewhere in prose; empty when its title is next to it. */
		alt?: string;
		class?: string;
	}

	let { album, alt = '', class: className = '' }: Props = $props();
</script>

<!-- The cover, or the tonal tile with the Album's initials it gets when it has no cover -->
<div
	class="flex aspect-square items-center justify-center overflow-hidden rounded-md bg-nested text-4xl font-bold text-ink-muted {className}"
	data-testid="album-cover"
>
	{#if album.coverUrl}
		<img src={album.coverUrl} {alt} class="h-full w-full object-cover" loading="lazy" />
	{:else}
		<span aria-hidden="true">{artworkInitials(album.title)}</span>
	{/if}
</div>
