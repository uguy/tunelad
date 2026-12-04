<script lang="ts">
	import { resolve } from '$app/paths';
	import type { Attachment } from 'svelte/attachments';
	import AbcViewer from '#lib/AbcViewer.svelte';
	import AddToPlaylist from '#lib/AddToPlaylist.svelte';
	import Comments from '#lib/Comments.svelte';
	import FavouriteButton from '#lib/FavouriteButton.svelte';
	import Icon from '#lib/Icon.svelte';
	import Menu from '#lib/ui/Menu.svelte';
	import { menuItemClass, menuItemDangerClass } from '#lib/ui/menuItem.js';
	import { formatOffset } from '#lib/offset.js';
	import { canChange } from '#lib/permissions.js';
	import { session } from '#lib/session.svelte.js';
	import IdentificationBadge from '../IdentificationBadge.svelte';
	import SearchTheNet from '#lib/ui/SearchTheNet.svelte';
	import TrackEditDrawer from './TrackEditDrawer.svelte';
	import {
		danceTypes,
		formatAdded,
		formatDuration,
		tuneName,
		tuneNames,
		tunePreview
	} from '../rows.js';
	import TrackService, { type Audio, type Track } from '../Tracks.js';

	interface Props {
		track: Track;
		/** The track's position in the list, from 0. */
		index: number;
		/** The track whole (its Performances), once fetched. */
		detail?: Track;
		/** The audio's state, for the formats the server converts. */
		audio?: Audio['status'];
		/** Whether the track can be played now. */
		playable: boolean;
		playing: boolean;
		loaded: boolean;
		compact: boolean;
		/** Whether the list shows the Album, Added and Time columns. */
		showAlbum?: boolean;
		showAdded: boolean;
		showTime: boolean;
		commentCount?: number;
		/** Whether the row offers a checkbox, and whether it is ticked; `selecting` is true while anything is selected. */
		selectable: boolean;
		selected: boolean;
		selecting: boolean;
		review: boolean;
		/** A file was chosen for a Catalogue Track: given, the row offers "Attach audio" to a logged-in account. */
		onattach?: (file: File) => void;
		/** The file chosen for this Catalogue Track is being sent. */
		attaching?: boolean;
		onplay: () => void;
		onplayoffset: (seconds: number) => void;
		onselect: (range: boolean) => void;
		ontagclick?: (tag: string) => void;
		/** The row came near the viewport: the list fetches the track whole, once. */
		onvisible: () => void;
		/** The track whole, fetched when the list has not already. */
		onloaddetail: () => Promise<Track | null>;
		onupdated: (track: Track) => void;
		ondeleted: () => void;
	}

	let {
		track,
		index,
		detail,
		audio,
		playable,
		playing,
		loaded,
		compact,
		showAlbum = true,
		showAdded,
		showTime,
		commentCount,
		selectable,
		selected,
		selecting,
		review,
		onattach,
		attaching = false,
		onplay,
		onplayoffset,
		onselect,
		ontagclick,
		onvisible,
		onloaddetail,
		onupdated,
		ondeleted
	}: Props = $props();

	const trackService = new TrackService();
	const uid = $props.id();

	const names = $derived(tuneNames(detail));
	const dances = $derived(danceTypes(detail));
	const preview = $derived(tunePreview(names));
	/** The Artist's page, when the Artist's id is known: the name is plain text otherwise. */
	const artistHref = $derived(
		track.artist && track.artistId
			? resolve(`/artists/${encodeURIComponent(track.artistId)}` as '/')
			: undefined
	);
	/** The row's second line: the Artist, then the Dance types, then the first Tune names; each only when known. */
	const secondLine = $derived(
		[
			{ testid: 'track-artist', text: track.artist ?? '', title: undefined, href: artistHref },
			{
				testid: 'track-dances',
				text: dances.join(' · '),
				title: undefined,
				href: undefined,
				accent: true
			},
			{ testid: 'track-tunes', text: preview, title: names.join(', '), href: undefined }
		].filter((part) => part.text)
	);
	const missing = $derived(
		[!track.albumId && 'No album', !track.set && 'No set'].filter(Boolean).join(' · ')
	);
	const hasSheet = $derived((detail?.performances ?? []).some((p) => p.abc));

	let expanded = $state(false);
	let commentsOpen = $state(false);
	let sheetOpen = $state(false);
	let identifying = $state(false);
	/** The Retry of a failed Identification is being sent. */
	let retrying = $state(false);
	/** The Track whole as it was when Retry was answered: the server cleared the failure, so the row says no more. */
	let retriedAt = $state.raw<Track>();
	const current = $derived(detail ?? track);
	const failed = $derived(current.identificationFailed === true && retriedAt !== current);
	let error = $state('');

	/** The row's controls: 44 px, 36 px in a Compact row where the row itself is the target. */
	const control = $derived(compact ? 'h-9 w-9' : 'h-11 w-11');

	function toggle() {
		expanded = !expanded;
		if (expanded && !detail) void onloaddetail();
	}

	/** Asks the list to fetch the track whole once the row comes near the viewport. */
	const whenVisible: Attachment = (element) => {
		if (track.catalogue) return;
		const observer = new IntersectionObserver(
			(entries) => {
				if (!entries.some((entry) => entry.isIntersecting)) return;
				observer.disconnect();
				onvisible();
			},
			{ rootMargin: '200px' }
		);
		observer.observe(element);
		return () => observer.disconnect();
	};

	let attachInput: HTMLInputElement | undefined = $state();

	function attachChosen(event: Event) {
		const input = event.currentTarget as HTMLInputElement;
		const file = input.files?.[0];
		input.value = '';
		if (file) onattach?.(file);
	}

	let editing = $state(false);
	let row: HTMLElement | undefined = $state();

	async function startEdit() {
		editing = true;
		error = '';
		// The list comes from search, which has no performances: the track is fetched whole
		if (!detail) void onloaddetail();
	}

	/** The drawer closed: the focus goes back to the row's actions, which the menu item that opened it left. */
	function editClosed() {
		editing = false;
		const label = `More actions for ${track.title}`;
		[...(row?.querySelectorAll('button') ?? [])]
			.find((button) => button.getAttribute('aria-label') === label)
			?.focus();
	}

	async function identifyAgain() {
		error = '';
		try {
			await trackService.identify(track.id);
			identifying = true;
		} catch (e) {
			error = (e as Error).message;
		}
	}

	/** Asks for the analysis again: the server clears the failure before it answers, and the live update follows. */
	async function retryIdentification() {
		error = '';
		retrying = true;
		try {
			await trackService.identify(track.id);
			retriedAt = current;
		} catch (e) {
			error = (e as Error).message;
		} finally {
			retrying = false;
		}
	}

	/** The search runs in the background: the page shows what it found when the live update refreshes it. */
	async function searchTheNet(): Promise<string> {
		await trackService.enrich(track.id);
		return 'Searching the net. What is found appears here when it is done.';
	}

	async function deleteTrack() {
		if (!window.confirm(`Delete "${track.title}"? This cannot be undone.`)) return;
		try {
			await trackService.delete(track.id);
			ondeleted();
		} catch (e) {
			error = (e as Error).message;
		}
	}
</script>

{#snippet status()}
	{#if track.catalogue}
		<span class="shrink-0 text-xs text-ink-muted" data-testid="no-audio">No audio yet</span>
	{/if}
	{#if audio === 'PENDING'}
		<span role="status" class="shrink-0 text-xs text-ink-muted" data-testid="audio-status">
			Preparing audio…
		</span>
	{:else if audio === 'FAILED'}
		<span role="status" class="shrink-0 text-xs text-danger" data-testid="audio-status">
			Audio could not be prepared.
		</span>
	{/if}
	{#if failed}
		<span class="flex shrink-0 flex-wrap items-center gap-x-2" data-testid="identification-failed">
			<span class="text-xs text-danger">Identification failed</span>
			{#if canChange(session.account, track)}
				<button
					type="button"
					class="hit rounded-full border border-line px-3 text-xs font-medium hover:bg-canvas disabled:opacity-50"
					aria-label={retrying ? undefined : `Retry the identification of ${track.title}`}
					aria-busy={retrying}
					disabled={retrying}
					onclick={retryIdentification}
				>
					{retrying ? 'Retrying…' : 'Retry'}
				</button>
			{/if}
		</span>
	{:else if retriedAt === current && current.identificationFailed}
		<span role="status" class="shrink-0 text-xs text-ink-muted">Listening to the track…</span>
	{/if}
{/snippet}

<div data-testid="track-{track.id}" class="group/row" bind:this={row} {@attach whenVisible}>
	<!-- The row opens on a click anywhere but on a control; the chevron is the same action for the keyboard -->
	<!-- svelte-ignore a11y_click_events_have_key_events, a11y_no_noninteractive_element_interactions -->
	<article
		class="grid cursor-pointer items-center gap-x-3 rounded-md px-2 transition-colors hover:bg-surface {track.catalogue
			? 'border border-dashed border-line'
			: ''} {compact
			? 'min-h-9 [grid-template-columns:var(--cols)]'
			: 'grid-cols-(--cols-narrow) py-2 sm:[grid-template-columns:var(--cols)]'} {loaded || selected
			? 'bg-accent-soft hover:bg-accent-soft'
			: ''}"
		data-loaded={loaded || undefined}
		onclick={(event) => {
			if (
				!(event.target as Element).closest('button, a, input, label, [role=menu], [role=menuitem]')
			)
				toggle();
		}}
	>
		{#if selectable}
			<label
				class="grid cursor-pointer place-items-center max-sm:w-11 pointer-coarse:w-11 {compact
					? 'h-9 max-sm:h-11 pointer-coarse:h-11'
					: 'h-11'} w-6"
			>
				<input
					type="checkbox"
					class="h-5 w-5 rounded-sm border-line text-accent-strong focus:ring-accent {selecting
						? ''
						: 'opacity-0 group-hover/row:opacity-100 pointer-coarse:opacity-100'} focus-visible:opacity-100"
					aria-label="Select {track.title}"
					checked={selected}
					onclick={(event) => onselect(event.shiftKey)}
				/>
			</label>
		{/if}

		<!-- The number is the play control: it shows the state of the track, and a play icon on hover and focus -->
		<button
			id="play-track-{track.id}-btn"
			type="button"
			aria-label="{playing ? 'pause' : 'play'} track {track.title} button"
			class="group/play relative grid place-items-center rounded-full text-sm tabular-nums transition-colors disabled:cursor-not-allowed disabled:opacity-50 {loaded
				? 'text-accent-ink'
				: 'text-ink-muted hover:text-ink'} {compact ? 'h-9 w-10' : 'h-11 w-11'}"
			disabled={!playable}
			onclick={onplay}
		>
			<span
				aria-hidden="true"
				class={loaded
					? 'hidden'
					: 'group-hover/play:hidden group-focus-visible/play:hidden group-hover/row:hidden pointer-coarse:hidden'}
			>
				{index + 1}
			</span>
			<Icon
				name={playing ? 'pause' : 'play'}
				class="h-5 w-5 {loaded
					? ''
					: 'hidden group-hover/row:block group-focus-visible/play:block pointer-coarse:block'}"
			/>
		</button>

		{#if !compact}
			<div
				class="hidden h-12 w-12 shrink-0 rounded-sm bg-nested sm:block"
				aria-hidden="true"
				data-testid="track-artwork"
			></div>
		{/if}

		<div class="min-w-0 leading-tight">
			{#if compact}
				<div class="flex min-w-0 items-baseline gap-2">
					<h2
						class="truncate text-sm font-medium {loaded ? 'text-accent-ink' : ''}"
						data-testid="track-title"
					>
						{track.title}
					</h2>
					{@render status()}
				</div>
			{:else}
				<h2
					class="line-clamp-2 text-base font-semibold break-words {loaded ? 'text-accent-ink' : ''}"
					data-testid="track-title"
					title={track.title}
				>
					{track.title}
				</h2>
				{#if secondLine.length}
					<p class="truncate text-sm text-ink-muted" data-testid="track-meta">
						{#each secondLine as part, i (part.testid)}
							{#if i > 0}<span aria-hidden="true" class="mx-1">·</span>{/if}<span
								data-testid={part.testid}
								title={part.title}
							>
								{#if part.href}
									<a href={part.href} class="hover:text-ink hover:underline">{part.text}</a>
								{:else}
									{part.text}
								{/if}
							</span>
						{/each}
					</p>
				{/if}
				{#if review && missing}
					<p class="text-xs font-medium text-ink-muted" data-testid="review-hint">{missing}</p>
				{/if}
				<div class="flex flex-wrap gap-x-2">{@render status()}</div>
			{/if}
		</div>

		{#if compact}
			<p class="truncate text-sm text-ink-muted" data-testid="track-artist">
				{#if artistHref}
					<a href={artistHref} class="hover:text-ink hover:underline">{track.artist}</a>
				{:else}
					{track.artist ?? ''}
				{/if}
			</p>
			<p
				class="truncate text-sm text-ink-muted"
				data-testid="track-tunes-column"
				title={names.join(' · ')}
			>
				{names.join(' · ')}
			</p>
		{/if}

		{#if showAlbum}
			<p
				class="hidden truncate text-sm text-ink-muted sm:block"
				data-testid="track-album"
				title={track.album ?? undefined}
			>
				{track.album || '—'}
			</p>
		{/if}
		{#if showAdded && !compact}
			<p class="hidden text-sm text-ink-muted sm:block" data-testid="track-added">
				{track.createdAt ? formatAdded(track.createdAt) : '—'}
			</p>
		{/if}
		{#if showTime}
			<p class="hidden text-sm text-ink-muted tabular-nums sm:block" data-testid="track-time">
				{track.durationSeconds ? formatDuration(track.durationSeconds) : '—'}
			</p>
		{/if}

		<div
			class="flex items-center justify-end {compact
				? ''
				: 'col-start-(--title-col) sm:col-start-auto'}"
		>
			{#if track.catalogue && onattach && session.account}
				<button
					type="button"
					class="hit shrink-0 rounded-full border border-line px-3 text-sm font-medium whitespace-nowrap hover:bg-canvas disabled:opacity-50"
					aria-label="Attach audio to {track.title}"
					disabled={attaching}
					onclick={() => attachInput?.click()}
				>
					{attaching ? 'Attaching…' : 'Attach audio'}
				</button>
				<input
					bind:this={attachInput}
					type="file"
					accept="audio/*,.mp3,.m4a,.flac,.ogg,.wav,.wma"
					class="sr-only"
					tabindex="-1"
					aria-hidden="true"
					onchange={attachChosen}
				/>
			{/if}
			<FavouriteButton trackId={track.id} title={track.title} class={control} />
			<AddToPlaylist trackId={track.id} title={track.title} class={control} />
			{#if canChange(session.account, track)}
				<Menu
					label="More actions for {track.title}"
					triggerClass="hit rounded-full text-ink-muted hover:bg-canvas hover:text-ink {control}"
					chevron={false}
				>
					{#snippet trigger()}<Icon name="more" class="h-5 w-5" />{/snippet}
					<button
						type="button"
						role="menuitem"
						aria-label="edit track {track.title}"
						class={menuItemClass}
						onclick={startEdit}
					>
						Edit
					</button>
					<button
						type="button"
						role="menuitem"
						aria-label="delete track {track.title}"
						class="{menuItemClass} {menuItemDangerClass}"
						onclick={deleteTrack}
					>
						Delete
					</button>
				</Menu>
			{:else if session.account}
				<!-- Keeps the other controls where they are in every row -->
				<span aria-hidden="true" class="shrink-0 {control}"></span>
			{/if}
			<button
				type="button"
				class="hit rounded-full text-ink-muted hover:bg-canvas hover:text-ink {control}"
				aria-label="show track {track.title} detail button"
				aria-expanded={expanded}
				aria-controls="track-details-{uid}"
				onclick={toggle}
			>
				<Icon name="chevron" class="h-5 w-5 transition-transform {expanded ? 'rotate-180' : ''}" />
			</button>
		</div>
	</article>

	{#if expanded}
		<div id="track-details-{uid}" class="details card mt-1 mb-2 p-4 text-sm leading-normal sm:mx-2">
			{#if track.owner || (track.tags ?? []).length}
				<div class="flex flex-wrap items-center justify-between gap-x-4 gap-y-2">
					<div class="flex flex-wrap items-center gap-2">
						{#each track.tags ?? [] as tag (tag)}
							<button type="button" class="group hit" onclick={() => ontagclick?.(tag)}>
								<span
									class="rounded-full bg-chip px-2.5 py-0.5 text-xs font-medium text-ink-muted group-hover:bg-accent-soft group-hover:text-accent-ink"
								>
									#{tag}
								</span>
							</button>
						{/each}
					</div>
					{#if track.owner}
						<p data-testid="track-owner">
							<span class="text-ink-muted">Owner:</span>
							{track.owner.displayName}
						</p>
					{/if}
				</div>
			{/if}
			{#if track.description}
				<p class="mt-2 whitespace-pre-line">{track.description}</p>
			{/if}
			{#if detail?.performances?.length}
				<h3 class="mt-3 font-medium">Tunes</h3>
				<ol
					class="mt-1 grid grid-cols-[auto_minmax(0,1fr)] gap-x-3 gap-y-1 sm:grid-cols-[auto_minmax(0,1fr)_auto_auto_auto]"
					aria-label="tunes of {track.title}"
				>
					{#each detail.performances ?? [] as performance (performance.position)}
						{@const name = tuneName(performance)}
						{@const offset = formatOffset(performance.startOffsetSeconds)}
						<li
							class="col-span-full grid grid-cols-subgrid items-baseline gap-y-1"
							data-testid="performance"
						>
							<span class="text-right text-ink-muted tabular-nums">{performance.position}.</span>
							<span class="min-w-0 break-words">
								{#if performance.tuneId}
									<a
										href={resolve('/tunes/[id]', { id: performance.tuneId })}
										class="font-medium text-ink underline decoration-ink-muted underline-offset-2 hover:decoration-ink focus-visible:decoration-ink"
									>
										{name}
									</a>
								{:else}
									{name}
									<span class="text-ink-muted">(not in the catalogue)</span>
								{/if}
								{#if performance.danceType}
									<span class="text-ink-muted capitalize">{performance.danceType}</span>
								{/if}
							</span>
							<span
								class="col-start-2 flex flex-wrap items-center gap-x-3 gap-y-1 sm:col-start-auto sm:contents"
							>
								{#if playable}
									<button
										type="button"
										class="-ml-1.5 inline-flex min-h-9 items-center gap-1 justify-self-start rounded-full px-1.5 text-ink-muted tabular-nums hover:bg-canvas hover:text-ink focus-visible:outline-2 focus-visible:outline-accent"
										aria-label="Play {name} from {offset}"
										data-testid="performance-start"
										onclick={() => onplayoffset(performance.startOffsetSeconds)}
									>
										<Icon name="play" class="h-3 w-3" />
										<span><span class="sr-only">starts at</span> {offset}</span>
									</button>
								{:else}
									<span class="text-ink-muted tabular-nums" data-testid="performance-start">
										<span class="sr-only">starts at</span>
										{offset}
									</span>
								{/if}
								<span class="text-ink-muted">
									{#if performance.key}key {performance.key}{/if}
								</span>
								<span class="justify-self-start">
									<IdentificationBadge state={performance.identification} />
								</span>
							</span>
							{#if performance.notes}
								<p class="col-start-2 col-end-[-1] whitespace-pre-line text-ink-muted">
									{performance.notes}
								</p>
							{/if}
						</li>
					{/each}
				</ol>
			{/if}

			<div class="mt-3 flex flex-wrap items-center gap-x-3 gap-y-1 border-t border-line pt-2">
				{#if hasSheet}
					<button
						type="button"
						class="hit gap-1 px-1 text-sm font-medium text-ink-muted hover:text-ink"
						aria-expanded={sheetOpen}
						aria-controls="track-sheet-{uid}"
						onclick={() => (sheetOpen = !sheetOpen)}
					>
						Sheet music
						<Icon
							name="chevron"
							class="h-4 w-4 transition-transform {sheetOpen ? 'rotate-180' : ''}"
						/>
					</button>
				{/if}
				<button
					type="button"
					class="hit gap-1 px-1 text-sm font-medium text-ink-muted hover:text-ink"
					aria-expanded={commentsOpen}
					aria-controls="track-comments-{uid}"
					onclick={() => (commentsOpen = !commentsOpen)}
				>
					Comments{commentCount === undefined ? '' : ` (${commentCount})`}
					<Icon
						name="chevron"
						class="h-4 w-4 transition-transform {commentsOpen ? 'rotate-180' : ''}"
					/>
				</button>
				{#if session.account}
					<SearchTheNet search={searchTheNet} />
				{/if}
				{#if detail?.performances?.length && canChange(session.account, track)}
					<button
						type="button"
						class="hit rounded-full border border-line px-3 text-sm font-medium hover:bg-canvas"
						aria-label="identify the tunes of {track.title} again"
						onclick={identifyAgain}
					>
						Identify again
					</button>
					{#if identifying}
						<p role="status" class="text-xs text-ink-muted">
							Listening to the track. Proposed starts appear here when it is done.
						</p>
					{/if}
				{/if}
			</div>

			{#if sheetOpen}
				<div id="track-sheet-{uid}" class="mt-3 flex flex-col gap-4">
					{#each detail?.performances ?? [] as performance (performance.position)}
						{#if performance.abc}
							<AbcViewer abc={performance.abc} title={tuneName(performance)} />
						{/if}
					{/each}
				</div>
			{/if}
			{#if commentsOpen}
				<div id="track-comments-{uid}" class="mt-3 border-t border-line pt-3">
					<Comments subject="tracks" id={track.id} />
				</div>
			{/if}
		</div>
	{/if}

	{#if editing}
		<TrackEditDrawer {track} {detail} {onupdated} onclose={editClosed} />
	{/if}

	{#if error}
		<p role="alert" class="mt-2 px-2 text-sm text-danger">{error}</p>
	{/if}
</div>

<style>
	.details {
		animation: reveal 0.25s ease;
	}

	@keyframes reveal {
		from {
			opacity: 0;
			transform: translateY(-0.25rem);
		}
		to {
			opacity: 1;
			transform: translateY(0);
		}
	}
</style>
