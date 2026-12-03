<script lang="ts">
	import { resolve } from '$app/paths';
	import { audioBadge, type Album } from '#lib/albums.svelte.js';
	import Icon from '#lib/Icon.svelte';
	import AlbumCover from './AlbumCover.svelte';

	interface Props {
		album: Album;
		/** The play button was activated: the page queues the album's tracks. */
		onplay: () => void;
		/** The album's tracks are being fetched to be queued. */
		busy?: boolean;
	}

	let { album, onplay, busy = false }: Props = $props();

	const badge = $derived(audioBadge(album));
	const year = $derived(album.releaseDate ? album.releaseDate.slice(0, 4) : '');
	const subtitle = $derived([year, album.artist].filter(Boolean).join(' · '));
</script>

<li
	class="group/card relative rounded-md p-2 transition-colors focus-within:bg-surface hover:bg-surface"
	data-testid="album-card"
>
	<div class="relative">
		<AlbumCover {album} class="w-full" />
		{#if badge}
			<span
				class="absolute top-2 left-2 rounded-full bg-header px-2 py-0.5 text-xs font-semibold text-on-header"
				data-testid="audio-badge"
			>
				{badge}
			</span>
		{/if}
		<button
			type="button"
			aria-label="Play {album.title}"
			class="absolute right-2 bottom-2 z-10 inline-flex h-11 w-11 items-center justify-center rounded-full bg-accent text-on-accent shadow-md transition-opacity hover:bg-accent-strong focus-visible:opacity-100 disabled:cursor-not-allowed disabled:bg-chip disabled:text-ink-muted pointer-coarse:opacity-100 {busy
				? 'opacity-100'
				: 'opacity-0 group-focus-within/card:opacity-100 group-hover/card:opacity-100'}"
			disabled={busy || !album.playableTrackCount}
			onclick={onplay}
		>
			<Icon name="play" class="h-6 w-6" />
		</button>
	</div>
	<h2 class="mt-2 min-w-0 truncate text-base font-semibold">
		<!-- the link covers the whole card; the play button sits above it -->
		<a
			href={resolve('/albums/[id]', { id: album.id })}
			class="after:absolute after:inset-0 after:content-['']"
			data-testid="album-title"
			title={album.title}
		>
			{album.title}
		</a>
	</h2>
	{#if subtitle}
		<p class="truncate text-sm text-ink-muted">{subtitle}</p>
	{/if}
</li>
