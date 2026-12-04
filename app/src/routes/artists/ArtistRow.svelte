<script lang="ts">
	import { resolve } from '$app/paths';
	import { needsInfo, profilePercent, type Artist } from '#lib/artists.js';
	import ArtistAvatar from './ArtistAvatar.svelte';

	interface Props {
		artist: Artist;
	}

	let { artist }: Props = $props();

	const href = $derived(resolve(`/artists/${encodeURIComponent(artist.id)}` as '/'));
	const percent = $derived(profilePercent(artist));
	const kind = $derived(
		artist.kind === 'band' ? 'Band' : artist.kind === 'musician' ? 'Musician' : 'Unclassified'
	);
	const subtitle = $derived(
		[(artist.instruments ?? []).join(', '), artist.origin].filter(Boolean).join(' · ')
	);
</script>

<li
	class="grid grid-cols-[minmax(0,1fr)_auto] items-center gap-x-4 gap-y-1 rounded-md px-3 py-2 transition-colors hover:bg-surface sm:grid-cols-[minmax(0,1fr)_7rem_4rem_4rem_4rem_10rem]"
	data-testid="artist-row"
>
	<div class="flex min-w-0 items-center gap-3">
		<ArtistAvatar {artist} class="h-10 w-10 text-sm" />
		<div class="min-w-0">
			<h2 class="truncate text-base font-medium">
				<a {href} data-testid="artist-name">{artist.name}</a>
			</h2>
			<p class="truncate text-sm text-ink-muted" data-testid="artist-subtitle">
				{subtitle || 'No details yet'}
			</p>
		</div>
	</div>
	<p class="justify-self-end sm:justify-self-start" data-testid="artist-kind">
		<span class="rounded-full bg-chip px-2.5 py-0.5 text-xs font-semibold text-ink-muted">
			{kind}
		</span>
	</p>
	<p class="hidden text-sm text-ink-muted tabular-nums sm:block" data-testid="artist-tracks">
		<span class="sr-only">Tracks </span>{artist.trackCount ?? 0}
	</p>
	<p class="hidden text-sm text-ink-muted tabular-nums sm:block" data-testid="artist-albums">
		<span class="sr-only">Albums </span>{artist.albumCount ?? 0}
	</p>
	<p class="hidden text-sm text-ink-muted tabular-nums sm:block" data-testid="artist-tunes">
		<span class="sr-only">Tunes </span>{artist.tuneCount ?? 0}
	</p>
	<div class="col-span-full flex flex-col gap-0.5 text-sm sm:col-span-1">
		<div class="flex items-center gap-2">
			<span
				class="h-1 w-20 overflow-hidden rounded-full bg-line"
				role="progressbar"
				aria-label="Profile of {artist.name}"
				aria-valuemin="0"
				aria-valuemax="100"
				aria-valuenow={percent}
			>
				<span
					class="block h-1 {percent < 50 ? 'bg-accent' : 'bg-ink-muted'}"
					style:width="{percent}%"
				></span>
			</span>
			<span class="text-ink-muted tabular-nums" data-testid="artist-profile">{percent}%</span>
		</div>
		{#if needsInfo(artist)}
			<a
				{href}
				class="font-semibold text-accent-ink hover:underline"
				data-testid="complete-details"
			>
				Complete details →
			</a>
		{/if}
	</div>
</li>
