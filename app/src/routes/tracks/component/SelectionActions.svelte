<script lang="ts">
	import { AlbumError, AlbumService, type Album } from '#lib/albums.svelte.js';
	import ArtistService from '#lib/artists.js';
	import { artworkGradient } from '#lib/artwork.js';
	import { playlists } from '#lib/playlists.svelte.js';
	import type { Selection } from '#lib/selection.svelte.js';
	import {
		artistsOf,
		commonArtist,
		refusalMessage,
		refusedTracks,
		selectedTracks,
		tracksOf
	} from '#lib/selectionActions.js';
	import { session } from '#lib/session.svelte.js';
	import Popover from '#lib/ui/Popover.svelte';
	import SuggestInput from '#lib/ui/SuggestInput.svelte';
	import { toast } from '#lib/ui/toast.svelte.js';
	import TrackService, { TrackChangeError, type Track } from '../Tracks.js';

	let {
		selection,
		tracks,
		onchanged
	}: {
		selection: Selection;
		/** The tracks of the list, in order: the selected ones are sent in this order and named from it. */
		tracks: Track[];
		/** Something about the Tracks changed on the server: the list reads them again. */
		onchanged?: () => void;
	} = $props();

	const albumService = new AlbumService();
	const artistService = new ArtistService();
	const trackService = new TrackService();
	const uid = $props.id();

	const picked = $derived(selectedTracks(tracks, selection.ids));
	const count = $derived(picked.length);
	const artist = $derived(commonArtist(picked));

	let busy = $state(false);

	/** What a successful action leaves behind: nothing selected, the panel shut, the list up to date. */
	function done(close: (restoreFocus?: boolean) => void) {
		selection.clear();
		close(false);
		onchanged?.();
	}

	// --- Add to album ---------------------------------------------------------------------------------------------

	let albumQuery = $state('');
	let albumResults = $state.raw<Album[]>([]);
	let albumsFailed = $state(false);
	let newAlbumArtist = $state('');
	let searchTimer: ReturnType<typeof setTimeout> | undefined;
	let searchId = 0;

	const title = $derived(albumQuery.trim());
	/** Whether the new Album's Artist is known from the selection, or has to be asked. */
	const artistKnown = $derived(artist !== null);
	const albumArtist = $derived((artist ?? newAlbumArtist).trim());

	function searchAlbums(wait = 200) {
		clearTimeout(searchTimer);
		const mine = ++searchId;
		searchTimer = setTimeout(async () => {
			try {
				const page = await albumService.search(albumQuery);
				if (mine !== searchId) return;
				albumResults = page.items;
				albumsFailed = false;
			} catch {
				if (mine === searchId) albumsFailed = true;
			}
		}, wait);
	}

	function openAlbums() {
		albumQuery = '';
		newAlbumArtist = '';
		searchAlbums(0);
	}

	function albumFailure(e: unknown, onto: Track[]) {
		if (e instanceof AlbumError && e.status === 403) {
			toast.error(refusalMessage(refusedTracks(session.account, picked, onto), 'added'));
		} else {
			toast.error(e instanceof Error ? e.message : 'Could not add the tracks. Try again.');
		}
	}

	async function addToAlbum(album: Album, close: (restoreFocus?: boolean) => void) {
		busy = true;
		const there = picked.filter((track) => track.albumId === album.id);
		try {
			await albumService.addTracks(
				album.id,
				picked.map((track) => track.id)
			);
			const added = count - there.length;
			const tail = there.length ? `, ${there.length} already there` : '';
			toast.show(
				added === 0
					? `${tracksOf(count)} already on “${album.title}”.`
					: `${tracksOf(added)} added to “${album.title}”${tail}.`
			);
			done(close);
		} catch (e) {
			albumFailure(e, there);
		} finally {
			busy = false;
		}
	}

	async function createAlbum(close: (restoreFocus?: boolean) => void) {
		if (!title || !albumArtist) return;
		busy = true;
		let created: Album;
		try {
			created = await albumService.create({ title, artist: albumArtist });
		} catch (e) {
			toast.error(
				e instanceof AlbumError && e.status === 409
					? `“${title}” by ${albumArtist} already exists. Choose it from the list.`
					: e instanceof Error
						? e.message
						: 'Could not create the album. Try again.'
			);
			busy = false;
			return;
		}
		busy = false;
		await addToAlbum(created, close);
	}

	// --- Add to playlist ------------------------------------------------------------------------------------------

	let creatingPlaylist = $state(false);
	let playlistName = $state('');

	async function addToPlaylist(
		playlist: { id: string; name: string; trackCount: number; updatedAt: string },
		close: (restoreFocus?: boolean) => void
	) {
		busy = true;
		const result = await playlists.addTracks(playlist, picked);
		busy = false;
		if (result) done(close);
	}

	async function createPlaylist(event: SubmitEvent, close: (restoreFocus?: boolean) => void) {
		event.preventDefault();
		if (!playlistName.trim()) return;
		busy = true;
		const created = await playlists.create(playlistName);
		busy = false;
		if (created) await addToPlaylist(created, close);
	}

	// --- Set artist -----------------------------------------------------------------------------------------------

	let artistName = $state('');

	async function setArtist(event: SubmitEvent, close: (restoreFocus?: boolean) => void) {
		event.preventDefault();
		const name = artistName.trim();
		if (!name) return;
		busy = true;
		try {
			await trackService.setArtist(
				picked.map((track) => track.id),
				name
			);
			toast.show(`Artist set to “${name}” on ${tracksOf(count)}.`);
			done(close);
		} catch (e) {
			toast.error(
				e instanceof TrackChangeError && e.status === 403
					? refusalMessage(refusedTracks(session.account, picked), 'changed')
					: e instanceof Error
						? e.message
						: 'Could not set the artist. Try again.'
			);
		} finally {
			busy = false;
		}
	}

	const field =
		'mt-2 block w-full rounded-md border-line text-sm focus:border-accent focus:ring-accent';
	const choice =
		'flex min-h-11 w-full items-center gap-3 rounded-md px-2 py-1 text-left text-sm hover:bg-canvas focus-visible:bg-canvas disabled:opacity-50';
</script>

<Popover label="Add to album" onopen={openAlbums}>
	{#snippet children(close)}
		<p class="font-semibold">Add {tracksOf(count)} to an album</p>
		<label class="sr-only" for="{uid}-album">Search albums or type a new title</label>
		<input
			id="{uid}-album"
			type="search"
			class={field}
			placeholder="Search albums or type a new title…"
			autocomplete="off"
			bind:value={albumQuery}
			oninput={() => searchAlbums()}
		/>
		<ul class="mt-2 max-h-64 overflow-y-auto" aria-label="Albums">
			{#each albumResults as album (album.id)}
				<li>
					<button
						type="button"
						class={choice}
						disabled={busy}
						onclick={() => addToAlbum(album, close)}
					>
						<span
							class="h-9 w-9 shrink-0 rounded-sm"
							style:background-image={artworkGradient(album.id)}
							aria-hidden="true"
						></span>
						<span class="min-w-0">
							<span class="block truncate font-medium">{album.title}</span>
							<span class="block truncate text-xs text-ink-muted">
								{[
									album.artist,
									album.releaseDate?.slice(0, 4),
									album.trackCount === undefined ? '' : tracksOf(album.trackCount)
								]
									.filter(Boolean)
									.join(' · ')}
							</span>
						</span>
					</button>
				</li>
			{/each}
		</ul>
		{#if albumsFailed}
			<p role="alert" class="mt-2 text-sm text-danger">Albums could not be loaded.</p>
		{:else if albumResults.length === 0 && !title}
			<p class="mt-2 text-sm text-ink-muted">There is no album yet. Type a title to create one.</p>
		{/if}
		{#if title}
			<div class="mt-2 border-t border-line pt-2">
				{#if !artistKnown}
					<label class="block text-sm font-medium" for="{uid}-artist">
						Artist of the new album
					</label>
					<SuggestInput
						id="{uid}-artist"
						class={field}
						placeholder={artistsOf(picked).length > 1 ? 'The selection has several' : 'Artist'}
						suggest={(typed) => artistService.suggest(typed)}
						bind:value={newAlbumArtist}
					/>
				{/if}
				<button
					type="button"
					class="{choice} mt-1 font-semibold text-accent-ink"
					disabled={busy || !albumArtist}
					onclick={() => createAlbum(close)}
				>
					<span
						class="grid h-9 w-9 shrink-0 place-items-center rounded-sm bg-canvas text-lg"
						aria-hidden="true"
					>
						+
					</span>
					<span class="min-w-0">
						<span class="block">
							Create “{title}”{albumArtist ? ` by ${albumArtist}` : ''}
						</span>
						{#if artistKnown}
							<span class="block text-xs font-normal text-ink-muted">
								Artist taken from the selection
							</span>
						{/if}
					</span>
				</button>
			</div>
		{/if}
	{/snippet}
</Popover>

<Popover
	label="Add to playlist"
	onopen={() => {
		creatingPlaylist = false;
		playlistName = '';
		void playlists.load();
	}}
>
	{#snippet children(close)}
		<p class="font-semibold">Add {tracksOf(count)} to a playlist</p>
		<ul class="mt-2 max-h-64 overflow-y-auto" aria-label="Playlists">
			{#each playlists.items as playlist (playlist.id)}
				<li>
					<button
						type="button"
						class="{choice} justify-between"
						disabled={busy}
						onclick={() => addToPlaylist(playlist, close)}
					>
						<span class="truncate">{playlist.name}</span>
						<span class="text-xs text-ink-muted tabular-nums">{playlist.trackCount}</span>
					</button>
				</li>
			{:else}
				<li class="px-2 py-2 text-sm text-ink-muted">You have no playlist yet.</li>
			{/each}
		</ul>
		<div class="mt-2 border-t border-line pt-2">
			{#if creatingPlaylist}
				<form class="flex gap-2" onsubmit={(event) => createPlaylist(event, close)}>
					<label class="sr-only" for="{uid}-playlist">Name of the new playlist</label>
					<input
						id="{uid}-playlist"
						class="min-w-0 flex-1 rounded-md border-line text-sm focus:border-accent focus:ring-accent"
						placeholder="Playlist name"
						maxlength="80"
						required
						bind:value={playlistName}
					/>
					<button type="submit" class="btn-accent" disabled={busy}>Create</button>
				</form>
			{:else}
				<button
					type="button"
					class="{choice} font-semibold text-accent-ink"
					onclick={() => (creatingPlaylist = true)}
				>
					New playlist
				</button>
			{/if}
		</div>
	{/snippet}
</Popover>

<Popover
	label="Set artist"
	onopen={() => {
		artistName = '';
	}}
>
	{#snippet children(close)}
		<form onsubmit={(event) => setArtist(event, close)}>
			<label class="block font-semibold" for="{uid}-set-artist">
				Artist of {tracksOf(count)}
			</label>
			<SuggestInput
				id="{uid}-set-artist"
				class={field}
				placeholder="Artist name"
				maxlength={200}
				suggest={(typed) => artistService.suggest(typed)}
				bind:value={artistName}
			/>
			<button type="submit" class="btn-accent mt-3" disabled={busy || !artistName.trim()}>
				Apply
			</button>
		</form>
	{/snippet}
</Popover>
