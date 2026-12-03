<script lang="ts">
	import type { Artist } from '#lib/artists.js';
	import Icon from '#lib/Icon.svelte';
	import { session } from '#lib/session.svelte.js';
	import { foundBy } from '#lib/enrichment.js';
	import FoundBy from '#lib/ui/FoundBy.svelte';
	import SearchTheNet from '#lib/ui/SearchTheNet.svelte';
	import ArtistAvatar from './ArtistAvatar.svelte';

	interface Props {
		artist: Artist;
		/** Whether the Artist has a Track to play. */
		playable: boolean;
		/** The Artist's Tracks are being fetched to be queued. */
		busy?: boolean;
		onplay: () => void;
		onshuffle: () => void;
		/** "Edit details" was activated; offered to a logged-in account only. */
		onedit: () => void;
		/** "Search the net" was activated; answers with what to tell the reader. Offered to a logged-in account only. */
		onsearch: () => Promise<string>;
	}

	let { artist, playable, busy = false, onplay, onshuffle, onedit, onsearch }: Props = $props();

	const kind = $derived(
		artist.kind === 'band' ? 'Band' : artist.kind === 'musician' ? 'Musician' : 'Artist'
	);
	const plural = (n: number, one: string, many: string) => `${n} ${n === 1 ? one : many}`;
	const facts = $derived(
		[
			plural(artist.trackCount ?? 0, 'track', 'tracks'),
			plural(artist.albumCount ?? 0, 'album', 'albums'),
			plural(artist.tuneCount ?? 0, 'tune', 'tunes'),
			(artist.instruments ?? []).join(', '),
			artist.origin ?? ''
		].filter(Boolean)
	);
</script>

<header class="flex flex-col gap-6" data-testid="artist-header">
	<div class="flex flex-col items-start gap-5 sm:flex-row sm:items-end">
		<ArtistAvatar
			{artist}
			alt="{artist.name} photo"
			class="h-40 w-40 text-5xl shadow-md sm:h-48 sm:w-48"
		/>
		<div class="min-w-0">
			<p class="text-sm font-medium text-ink-muted" data-testid="artist-kind">{kind}</p>
			<h1 class="text-4xl font-bold tracking-tight text-balance">{artist.name}</h1>
			<p class="mt-2 text-ink-muted" data-testid="artist-facts">
				{#each facts as fact, i (fact)}
					{#if i > 0}<span aria-hidden="true" class="mx-1">·</span>{/if}{fact}
				{/each}
			</p>
			{#if artist.photoUrl && foundBy(artist.detailSources?.photo)}
				<p class="mt-1 text-xs text-ink-muted">
					Photo <FoundBy source={artist.detailSources?.photo} />
				</p>
			{/if}
		</div>
	</div>

	<div class="flex flex-wrap items-center gap-3">
		<button
			type="button"
			class="inline-flex h-14 w-14 items-center justify-center rounded-full bg-accent text-on-accent shadow-sm transition-colors hover:bg-accent-strong disabled:cursor-not-allowed disabled:bg-chip disabled:text-ink-muted"
			aria-label="Play {artist.name}"
			disabled={!playable || busy}
			onclick={onplay}
		>
			<Icon name="play" class="h-7 w-7" />
		</button>
		<button type="button" class="btn-quiet" disabled={!playable || busy} onclick={onshuffle}>
			Shuffle
		</button>
		{#if session.account}
			<button type="button" class="btn-quiet" onclick={onedit}>Edit details</button>
			<SearchTheNet search={onsearch} />
		{/if}
	</div>
</header>
