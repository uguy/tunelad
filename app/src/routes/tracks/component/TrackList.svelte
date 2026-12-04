<script lang="ts">
	import { refreshOnLive } from '#lib/liveRefresh.js';
	import EmptyState from '#lib/ui/EmptyState.svelte';
	import CommentService from '#lib/comments.js';
	import { player } from '#lib/player.svelte.js';
	import type { Selection } from '#lib/selection.svelte.js';
	import { session } from '#lib/session.svelte.js';
	import { live } from '#lib/live.svelte.js';
	import { viewMode } from '#lib/viewMode.svelte.js';
	import TrackRow from './TrackRow.svelte';
	import TrackService, { CONVERTED_FORMATS, type Audio, type Track } from '../Tracks.js';

	interface Props {
		/** The tracks to show; playing one of them makes this list the player's queue. */
		tracks?: Track[];
		/** A tag of a track was clicked. */
		ontagclick?: (tag: string) => void;
		/** A track was edited: `track` is the track as the server now has it. */
		onupdated?: (track: Track) => void;
		/** A track was deleted. */
		ondeleted?: (trackId: string) => void;
		/** The list is the review queue: each track says what it lacks, and an empty list is good news. */
		review?: boolean;
		/** Whether the Album column is shown: not on an Album's own page, where every row is on it. */
		showAlbum?: boolean;
		/** A file was chosen for a Catalogue Track: given, its row offers "Attach audio" to a logged-in account. */
		onattach?: (track: Track, file: File) => void;
		/** The Catalogue Track whose file is being sent. */
		attaching?: string | null;
		/** The selection the rows feed, for a logged-in visitor; without one the rows have no checkbox. */
		selection?: Selection;
	}

	let {
		tracks = [],
		ontagclick,
		onupdated,
		ondeleted,
		review = false,
		showAlbum = true,
		onattach,
		attaching = null,
		selection
	}: Props = $props();

	const trackService = new TrackService();
	const compact = $derived(viewMode.compact);
	const order = $derived(tracks.map((track) => track.id));
	const showAdded = $derived(tracks.some((track) => track.createdAt));
	const showTime = $derived(tracks.some((track) => track.durationSeconds));

	const selectable = $derived(!!selection && !!session.account);

	/** The actions column grows when a row offers "Attach audio", so the button keeps its label on one line. */
	const actionsWidth = $derived(
		onattach && session.account && tracks.some((track) => track.catalogue) ? '15rem' : '11rem'
	);

	/** The grid of the header and of every row, one share per column; the first is the checkbox of a selectable list. */
	const columns = $derived(
		(selectable ? '1.5rem ' : '') +
			(compact
				? `2.5rem minmax(0,2fr) minmax(0,1.2fr) minmax(0,2.5fr)${showAlbum ? ' minmax(0,1.2fr)' : ''}${showTime ? ' 3.5rem' : ''} ${actionsWidth}`
				: `2.75rem 3rem minmax(0,1fr)${showAlbum ? ' minmax(0,12rem)' : ''}${showAdded ? ' 7rem' : ''}${showTime ? ' 3.5rem' : ''} ${actionsWidth}`)
	);
	/** The phone's grid: the play control and the title, with the actions under the title. */
	const columnsNarrow = $derived(`${selectable ? 'auto ' : ''}auto minmax(0,1fr)`);

	let alive = true;
	$effect(() => () => {
		alive = false;
	});

	/** The state of the audio of the tracks the server converts, by track id: known once fetched. */
	let audios = $state<Record<string, Audio['status']>>({});
	// eslint-disable-next-line svelte/prefer-svelte-reactivity -- deliberately not reactive
	const audioRequested = new Set<string>();

	function loadAudio(trackId: string) {
		trackService.findAudio(trackId).then((audio) => {
			if (alive && audio) audios[trackId] = audio.status;
		});
	}

	// Only tracks in a converted format ask: the others play as they are. The server says when the conversion ends,
	// so there is no polling.
	$effect(() => {
		for (const track of tracks) {
			if (CONVERTED_FORMATS.includes(track.format) && !audioRequested.has(track.id)) {
				audioRequested.add(track.id);
				loadAudio(track.id);
			}
		}
	});
	$effect(() => {
		const stopPrepared = live.on('audio.prepared', ({ id }) => {
			if (id && audioRequested.has(id)) loadAudio(id);
		});
		const stopReconnect = live.onReconnect(() => audioRequested.forEach(loadAudio));
		return () => {
			stopPrepared();
			stopReconnect();
		};
	});

	/** Whether the track can be played now: a converted format waits for the server to say so. */
	function playable(track: Track): boolean {
		if (track.catalogue) return false;
		return !CONVERTED_FORMATS.includes(track.format) || audios[track.id] === 'READY';
	}

	/** The tracks as `GET /api/tracks/{id}` gives them, with their set and performances, fetched when needed. */
	let details = $state<Record<string, Track>>({});
	/** Tracks whose detail has been asked for by the list itself, so each is fetched once. Bookkeeping only. */
	// eslint-disable-next-line svelte/prefer-svelte-reactivity -- deliberately not reactive
	const detailRequested = new Set<string>();

	async function loadDetail(trackId: string): Promise<Track | null> {
		const track = await trackService.findOne(trackId);
		if (track && alive) details[trackId] = track;
		return track;
	}

	/** The track whole: fetched, or the track itself when it came with its Performances (an Album's Tracks do). */
	function detailOf(track: Track): Track | undefined {
		return details[track.id] ?? (track.performances?.length ? track : undefined);
	}

	/** A row came near the viewport: its Tunes are fetched, once. */
	function detailWhenVisible(trackId: string) {
		const track = tracks.find((t) => t.id === trackId);
		if (details[trackId] || detailRequested.has(trackId) || track?.performances?.length) return;
		detailRequested.add(trackId);
		void loadDetail(trackId);
	}

	// Identification proposes performances some time after the upload; the track is indexed again when it does. Details
	// that were never asked for are left alone.
	$effect(() => {
		const refreshDetail = (id?: string) => {
			if (id && details[id]) void loadDetail(id);
		};
		const stopIndexed = live.on('track.indexed', ({ id }) => refreshDetail(id));
		// A failed Identification, and its Retry, are announced this way
		const stopPerformance = live.on('performance.changed', ({ id }) => refreshDetail(id));
		const stopReconnect = live.onReconnect(() => Object.keys(details).forEach(refreshDetail));
		return () => {
			stopIndexed();
			stopPerformance();
			stopReconnect();
		};
	});

	/** Plays the track, or pauses and resumes it when loaded. */
	function play(index: number) {
		if (playable(tracks[index])) player.playFrom(tracks, index);
	}

	const commentService = new CommentService();
	/** The number of comments of each displayed track, known once fetched. */
	let commentCounts = $state<Record<string, number>>({});

	async function loadCommentCounts() {
		const ids = tracks.map((track) => track.id);
		if (!ids.length) return;
		try {
			const counts = await commentService.countTracks(ids);
			if (alive) commentCounts = { ...commentCounts, ...counts };
		} catch {
			// The toggle then shows no count; the comments themselves still open
		}
	}

	// Counted again when the displayed tracks change, and when anyone comments
	$effect(() => {
		void tracks.map((track) => track.id).join();
		void loadCommentCounts();
	});
	$effect(() => refreshOnLive(live, ['comment.changed'], () => void loadCommentCounts()));

	// What the list no longer shows cannot stay selected
	$effect(() => selection?.prune(order));
</script>

<div
	id="track-list"
	class="flex w-full flex-col"
	style:--cols={columns}
	style:--cols-narrow={columnsNarrow}
	style:--title-col={selectable ? 3 : 2}
>
	{#if tracks.length === 0 && review}
		<EmptyState title="Nothing to review">Every track has its album and its set.</EmptyState>
	{:else if tracks.length === 0}
		<EmptyState title="No tracks found">Try other words, or upload a track of your own.</EmptyState>
	{:else}
		<div
			aria-hidden="true"
			class="mb-1 hidden items-center gap-x-3 border-b border-line px-2 py-2 text-xs font-medium tracking-wide text-ink-muted uppercase [grid-template-columns:var(--cols)] sm:grid"
			data-testid="track-header"
		>
			{#if selectable}<span></span>{/if}
			<span class="text-center">#</span>
			{#if !compact}<span></span>{/if}
			<span>Title</span>
			{#if compact}
				<span>Artist</span>
				<span>Tunes</span>
			{/if}
			{#if showAlbum}<span>Album</span>{/if}
			{#if showAdded && !compact}<span>Added</span>{/if}
			{#if showTime}<span>Time</span>{/if}
			<span></span>
		</div>
		{#each tracks as track, index (track.id)}
			<TrackRow
				{track}
				{index}
				detail={detailOf(track)}
				audio={audios[track.id]}
				playable={playable(track)}
				playing={player.isPlaying(track.id)}
				loaded={player.isLoaded(track.id)}
				{compact}
				{showAlbum}
				{showAdded}
				{showTime}
				commentCount={commentCounts[track.id]}
				{selectable}
				selected={selection?.has(track.id) ?? false}
				selecting={(selection?.count ?? 0) > 0}
				{review}
				onattach={onattach ? (file) => onattach(track, file) : undefined}
				attaching={attaching === track.id}
				onplay={() => play(index)}
				onplayoffset={(seconds) => player.playFromOffset(tracks, index, seconds)}
				onselect={(range) => selection?.toggle(track.id, order, range)}
				{ontagclick}
				onvisible={() => detailWhenVisible(track.id)}
				onloaddetail={() => loadDetail(track.id)}
				onupdated={(updated) => {
					details[track.id] = updated;
					onupdated?.(updated);
				}}
				ondeleted={() => ondeleted?.(track.id)}
			/>
		{/each}
	{/if}
</div>
