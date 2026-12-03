<script lang="ts">
	import { page } from '$app/state';
	import { resolve } from '$app/paths';
	import { onMount } from 'svelte';
	import AlbumCard from '../../albums/AlbumCard.svelte';
	import { AlbumService, playAlbum, type Album } from '#lib/albums.svelte.js';
	import ArtistService, { shuffled, type Artist } from '#lib/artists.js';
	import { foundMessage } from '#lib/enrichment.js';
	import { live } from '#lib/live.svelte.js';
	import { refreshOnLive } from '#lib/liveRefresh.js';
	import { player, type PlayerTrack } from '#lib/player.svelte.js';
	import { session } from '#lib/session.svelte.js';
	import EmptyState from '#lib/ui/EmptyState.svelte';
	import SearchTheNet from '#lib/ui/SearchTheNet.svelte';
	import TrackList from '../../tracks/component/TrackList.svelte';
	import type { Track } from '../../tracks/Tracks.js';
	import ArtistAbout from '../ArtistAbout.svelte';
	import ArtistEditDialog from '../ArtistEditDialog.svelte';
	import ArtistHeader from '../ArtistHeader.svelte';
	import ArtistMembers from '../ArtistMembers.svelte';

	const service = new ArtistService();
	const albumService = new AlbumService();
	const id = $derived(page.params.id ?? '');

	/** How many Tracks the page shows before "Show more tracks". */
	const TRACKS_SHOWN = 10;

	let artist = $state.raw<Artist | null>(null);
	let albums = $state.raw<Album[]>([]);
	let tracks = $state.raw<Track[]>([]);
	let tracksCursor = $state<string | null>(null);
	let status = $state<'loading' | 'ready' | 'notfound' | 'error'>('loading');
	/** What the editor is asked for ("Edit details" or a "+ Add…" link); null while it is closed. The dialog of the
	 * Artist edit mounts on it. */
	let editor = $state<'details' | null>(null);
	/** The album or Artist Tracks being fetched to be played. */
	let starting = $state<string | null>(null);
	let problem = $state('');
	/** Set when the photo was changed: the new one is asked for under a new address, past the browser's cached image. */
	let photoStamp = 0;

	/** The Artist's Tracks as rows: they are all by it, so each names it with its id. */
	function byArtist(items: Track[]): Track[] {
		return items.map((track) => ({ ...track, artistId: id, artist: track.artist ?? artist?.name }));
	}

	/** The latest load: an answer for a page the visitor has left must not replace the current one. */
	let latest = 0;
	async function load() {
		const mine = ++latest;
		const wanted = id;
		try {
			const [found, theAlbums, first] = await Promise.all([
				service.get(wanted),
				service.albums(wanted),
				service.tracks(wanted, null, TRACKS_SHOWN)
			]);
			if (mine !== latest) return;
			artist =
				photoStamp && found.photoUrl
					? { ...found, photoUrl: `${found.photoUrl}?v=${photoStamp}` }
					: found;
			albums = theAlbums;
			tracks = first.items;
			tracksCursor = first.nextCursor;
			status = 'ready';
		} catch (e) {
			if (mine !== latest) return;
			status = (e as { status?: number }).status === 404 ? 'notfound' : 'error';
		}
	}

	$effect(() => {
		void id;
		artist = null;
		albums = [];
		tracks = [];
		tracksCursor = null;
		problem = '';
		status = 'loading';
		void load();
		return () => latest++;
	});

	// What others change meanwhile, and what was missed while the connection was down
	onMount(() => refreshOnLive(live, ['artist.changed', 'album.changed'], () => void load()));

	/** "Search the net": the server stores what the sources know, so the page reads the Artist again. */
	async function searchTheNet(): Promise<string> {
		const found = await service.enrich(id);
		if (found.filled.includes('photo')) photoStamp = Date.now();
		await load();
		return foundMessage(found);
	}

	async function showMore() {
		if (!tracksCursor) return;
		try {
			const next = await service.tracks(id, tracksCursor, TRACKS_SHOWN);
			tracks = [...tracks, ...next.items];
			tracksCursor = next.nextCursor;
		} catch {
			problem = 'More tracks could not be loaded.';
		}
	}

	/** Every Track of the Artist with audio, as a queue: all the pages are read. */
	async function queue(): Promise<PlayerTrack[]> {
		const all: Track[] = [];
		let cursor: string | null = null;
		do {
			const next = await service.tracks(id, cursor, 100);
			all.push(...next.items);
			cursor = next.nextCursor;
		} while (cursor);
		return byArtist(all).filter((track) => !track.catalogue);
	}

	async function start(shuffle: boolean) {
		problem = '';
		starting = 'artist';
		try {
			const toPlay = await queue();
			if (toPlay.length === 0) {
				problem = `${artist?.name ?? 'This artist'} has no audio to play yet.`;
				return;
			}
			player.playFrom(shuffle ? shuffled(toPlay) : toPlay, 0);
			player.paused = false;
		} catch {
			problem = `${artist?.name ?? 'This artist'} could not be played.`;
		} finally {
			starting = null;
		}
	}

	/** The list gives no tracks: the album is fetched whole to queue them. */
	async function playAnAlbum(album: Album) {
		problem = '';
		starting = album.id;
		try {
			const whole = await albumService.get(album.id);
			if (!whole || !playAlbum(whole)) problem = `${album.title} has no audio to play yet.`;
		} catch {
			problem = `${album.title} could not be played.`;
		} finally {
			starting = null;
		}
	}

	const rows = $derived(byArtist(tracks));
	const playable = $derived((artist?.trackCount ?? 0) > 0);
	const topTunes = $derived(artist?.topTunes ?? []);
</script>

<svelte:head>
	<title>Tune Lad - {artist?.name ?? 'Artist'}</title>
</svelte:head>

<section class="mx-auto flex w-full max-w-5xl flex-col gap-8" data-editing={editor ?? undefined}>
	<a href={resolve('/artists')} class="text-sm font-medium text-ink-muted hover:text-ink">
		← Artists
	</a>

	{#if status === 'loading'}
		<p class="text-ink-muted" role="status">Loading…</p>
	{:else if status === 'notfound'}
		<h1 class="text-3xl font-bold tracking-tight">Artist not found</h1>
	{:else if status === 'error' || !artist}
		<p role="alert" class="rounded-md bg-danger-soft px-3 py-2 text-sm text-danger">
			The artist could not be loaded.
		</p>
	{:else}
		<ArtistHeader
			{artist}
			{playable}
			busy={starting === 'artist'}
			onplay={() => void start(false)}
			onshuffle={() => void start(true)}
			onedit={() => (editor = 'details')}
			onsearch={searchTheNet}
		/>

		{#if problem}
			<p role="alert" class="rounded-md bg-danger-soft px-3 py-2 text-sm text-danger">{problem}</p>
		{/if}

		<section aria-labelledby="artist-albums-heading">
			<h2 id="artist-albums-heading" class="mb-3 text-xl font-semibold tracking-tight">Albums</h2>
			{#if albums.length === 0}
				<EmptyState title="No albums yet">
					{#if session.account}
						<div class="flex flex-wrap justify-center gap-2">
							<SearchTheNet search={searchTheNet} />
						</div>
					{/if}
				</EmptyState>
			{:else}
				<ul
					class="grid grid-cols-2 gap-x-2 gap-y-4 sm:grid-cols-3 md:grid-cols-4 xl:grid-cols-5"
					aria-label="albums of {artist.name}"
				>
					{#each albums as album (album.id)}
						<AlbumCard
							{album}
							busy={starting === album.id}
							onplay={() => void playAnAlbum(album)}
						/>
					{/each}
				</ul>
			{/if}
		</section>

		{#if tracks.length > 0}
			<section aria-labelledby="artist-tracks-heading">
				<h2 id="artist-tracks-heading" class="mb-3 text-xl font-semibold tracking-tight">Tracks</h2>
				<TrackList tracks={rows} onupdated={() => void load()} ondeleted={() => void load()} />
				{#if tracksCursor}
					<button type="button" class="btn-quiet mt-3" onclick={() => void showMore()}>
						Show more tracks
					</button>
				{/if}
			</section>
		{/if}

		{#if topTunes.length > 0}
			<section aria-labelledby="artist-tunes-heading">
				<h2 id="artist-tunes-heading" class="mb-3 text-xl font-semibold tracking-tight">
					Tunes played most
				</h2>
				<ul class="flex flex-wrap gap-2" aria-label="tunes played most by {artist.name}">
					{#each topTunes as tune (tune.id)}
						<li>
							<a
								href={resolve('/tunes/[id]', { id: tune.id })}
								class="hit inline-flex gap-1.5 rounded-full bg-chip px-3 text-sm font-medium hover:bg-accent-soft"
							>
								{tune.name}
								<span class="text-ink-muted tabular-nums">
									{tune.trackCount}<span class="sr-only"> tracks</span>
								</span>
							</a>
						</li>
					{/each}
				</ul>
			</section>
		{/if}

		<div class="grid gap-6 md:grid-cols-2">
			<ArtistAbout {artist} onedit={() => (editor = 'details')} />
			<ArtistMembers {artist} onedit={() => (editor = 'details')} />
		</div>

		{#if editor}
			<ArtistEditDialog
				{artist}
				onsaved={(photoChanged) => {
					if (photoChanged) photoStamp = Date.now();
					void load();
				}}
				onclose={() => (editor = null)}
			/>
		{/if}
	{/if}
</section>
