<script lang="ts">
	import { goto } from '$app/navigation';
	import { page } from '$app/state';
	import { resolve } from '$app/paths';
	import { onMount } from 'svelte';
	import { AlbumService, isBy, playAlbum, type Album } from '#lib/albums.svelte.js';
	import { albumMessage } from '#lib/enrichment.js';
	import { live } from '#lib/live.svelte.js';
	import { refreshOnLive } from '#lib/liveRefresh.js';
	import TrackList from '../../tracks/component/TrackList.svelte';
	import TrackService, { checkFile, TrackUploadError, type Track } from '../../tracks/Tracks.js';
	import AlbumEditDialog from '../AlbumEditDialog.svelte';
	import AlbumHeader from '../AlbumHeader.svelte';

	const service = new AlbumService();
	const trackService = new TrackService();
	const id = $derived(page.params.id ?? '');

	let album = $state.raw<Album | null>(null);
	let status = $state<'loading' | 'ready' | 'notfound' | 'error'>('loading');
	/** Which tab of the Album edit dialog is asked for ("Edit album" or "Add tracks"); null while it is closed. */
	let editor = $state<'details' | 'tracks' | null>(null);
	/** The Catalogue Track whose audio is being sent. */
	let attaching = $state<string | null>(null);
	let problem = $state('');

	async function load() {
		try {
			album = await service.get(id);
			status = album ? 'ready' : 'notfound';
		} catch {
			status = 'error';
		}
	}

	onMount(load);

	/** A cover keeps its URL when it changes, so the browser would show the old image: a query parameter makes it new. */
	function withFreshCover(loaded: Album | null): Album | null {
		if (!loaded?.coverUrl) return loaded;
		const sep = loaded.coverUrl.includes('?') ? '&' : '?';
		return { ...loaded, coverUrl: `${loaded.coverUrl}${sep}v=${Date.now()}` };
	}

	async function saved(coverChanged: boolean) {
		await load();
		if (coverChanged) album = withFreshCover(album);
	}

	/** "Search the net": what the sources know is stored by the server, so the page reads the Album again. */
	async function searchTheNet(): Promise<string> {
		const summary = await service.enrich(id);
		await saved(summary.filled.includes('cover'));
		return albumMessage(summary);
	}

	// Tracks come and go, and audio gets attached; also what was missed while the connection was down
	onMount(() => refreshOnLive(live, ['album.changed'], () => void load()));

	/** A Track by the Album's Artist links to it: the API gives the Artist's id on the Album only. */
	const tracks = $derived(
		(album?.tracks ?? []).map((track) =>
			!track.artistId && album?.artistId && track.artist && isBy(album, track.artist)
				? { ...track, artistId: album.artistId }
				: track
		)
	);
	const playable = $derived(tracks.some((track) => !track.catalogue));

	function play() {
		if (album) playAlbum(album);
	}

	async function attach(track: Track, file: File) {
		problem = checkFile(file) ?? '';
		if (problem) return;
		attaching = track.id;
		try {
			await trackService.attachAudio(track.id, file);
			await load();
		} catch (e) {
			problem =
				e instanceof TrackUploadError
					? e.message
					: `The audio could not be attached to ${track.title}.`;
		} finally {
			attaching = null;
		}
	}
</script>

<svelte:head>
	<title>Tune Lad - {album?.title ?? 'Album'}</title>
</svelte:head>

<section class="mx-auto flex w-full max-w-5xl flex-col gap-6" data-editing={editor ?? undefined}>
	<a href={resolve('/albums')} class="text-sm font-medium text-ink-muted hover:text-ink">
		← Albums
	</a>

	{#if status === 'loading'}
		<p class="text-ink-muted" role="status">Loading…</p>
	{:else if status === 'notfound'}
		<h1 class="text-3xl font-bold tracking-tight">Album not found</h1>
	{:else if status === 'error' || !album}
		<p role="alert" class="rounded-md bg-danger-soft px-3 py-2 text-sm text-danger">
			The album could not be loaded.
		</p>
	{:else}
		<AlbumHeader
			{album}
			{playable}
			onplay={play}
			onedit={() => (editor = 'details')}
			onadd={() => (editor = 'tracks')}
			onsearch={searchTheNet}
		/>

		{#if editor}
			<AlbumEditDialog
				{album}
				tab={editor}
				onsaved={saved}
				ondeleted={() => void goto(resolve('/albums'))}
				onclose={() => (editor = null)}
			/>
		{/if}

		{#if problem}
			<p role="alert" class="rounded-md bg-danger-soft px-3 py-2 text-sm text-danger">{problem}</p>
		{/if}

		{#if tracks.length === 0}
			<p class="card p-6 text-ink-muted">This album has no tracks yet.</p>
		{:else}
			<h2 class="sr-only">Tracks</h2>
			<TrackList
				{tracks}
				showAlbum={false}
				onattach={attach}
				{attaching}
				onupdated={() => void load()}
				ondeleted={() => void load()}
			/>
		{/if}
	{/if}
</section>
