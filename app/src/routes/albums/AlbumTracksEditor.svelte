<script lang="ts">
	import { onMount, tick } from 'svelte';
	import Icon from '#lib/Icon.svelte';
	import type { Selection } from '#lib/selection.svelte.js';
	import { formatDuration } from '../tracks/rows.js';
	import TrackService, { type Track } from '../tracks/Tracks.js';

	interface Props {
		/** The Tracks as the Album will have them on Save, in order: reordered, removed from and added to here. */
		rows: Track[];
		/** The Tracks selected on the Tracks page, offered to add. */
		selection: Selection;
	}

	let { rows = $bindable(), selection }: Props = $props();

	const trackService = new TrackService();
	const uid = $props.id();

	/** What the live region says about the last change. */
	let announcement = $state('');
	let announced = $state(0);
	let dragging = $state<number | null>(null);
	let over = $state<number | null>(null);

	const heldIds = $derived(new Set(rows.map((row) => row.id)));

	function announce(text: string) {
		announcement = text;
		// An identical message is rendered anew, so that it is read again
		announced++;
	}

	/** Moves the row to the position (0-based) and says so. */
	function move(from: number, to: number) {
		if (from === to || to < 0 || to >= rows.length) return;
		const next = [...rows];
		const [row] = next.splice(from, 1);
		next.splice(to, 0, row);
		rows = next;
		announce(`Moved ${row.title} to position ${to + 1} of ${next.length}`);
	}

	/** A move by button keeps the focus on the same button, or on its twin when the Track reached an end. */
	async function step(index: number, delta: -1 | 1) {
		const id = rows[index].id;
		move(index, index + delta);
		await tick();
		const at = rows.findIndex((row) => row.id === id);
		const wanted =
			delta === -1 && at > 0 ? 'up' : delta === 1 && at < rows.length - 1 ? 'down' : null;
		const other = delta === -1 ? 'down' : 'up';
		document.getElementById(`${uid}-${id}-${wanted ?? other}`)?.focus();
	}

	function remove(index: number) {
		const [row] = rows.splice(index, 1);
		rows = [...rows];
		announce(`Removed ${row.title}`);
	}

	function add(track: Track) {
		if (heldIds.has(track.id)) return;
		rows = [...rows, track];
		announce(`Added ${track.title} at position ${rows.length} of ${rows.length}`);
	}

	function endDrag() {
		dragging = null;
		over = null;
	}

	function dragStart(event: DragEvent, index: number) {
		dragging = index;
		if (!event.dataTransfer) return;
		event.dataTransfer.effectAllowed = 'move';
		event.dataTransfer.setData('text/plain', rows[index].id);
		const item = (event.currentTarget as HTMLElement).closest('li');
		if (item) event.dataTransfer.setDragImage(item, 16, 16);
	}

	function dragOver(event: DragEvent, index: number) {
		if (dragging === null) return;
		event.preventDefault();
		over = index;
	}

	function drop(event: DragEvent, index: number) {
		event.preventDefault();
		if (dragging !== null) move(dragging, index);
		endDrag();
	}

	// --- The Tracks to add: the selection, and a search of all Tracks ----------------------------------------------

	let picked = $state.raw<Track[]>([]);
	let query = $state('');
	let found = $state.raw<Track[]>([]);
	let searchFailed = $state(false);
	let searched = $state('');
	let timer: ReturnType<typeof setTimeout> | undefined;
	let searchId = 0;

	onMount(() => {
		void loadSelection();
		return () => clearTimeout(timer);
	});

	/** The selected Tracks as the server has them; one that cannot be had is left out. */
	async function loadSelection() {
		const tracks = await Promise.all(
			selection.ids.map((id) => trackService.findOne(id).catch(() => null))
		);
		picked = tracks.filter((track): track is Track => track !== null);
	}

	function search() {
		clearTimeout(timer);
		const mine = ++searchId;
		const text = query.trim();
		if (!text) {
			found = [];
			searched = '';
			searchFailed = false;
			return;
		}
		timer = setTimeout(async () => {
			try {
				const page = await trackService.findAll(text);
				if (mine !== searchId) return;
				found = page.items;
				searched = text;
				searchFailed = false;
			} catch {
				if (mine === searchId) searchFailed = true;
			}
		}, 250);
	}

	const offeredSelection = $derived(picked.filter((track) => !heldIds.has(track.id)));
	const offeredFound = $derived(found.filter((track) => !heldIds.has(track.id)));
</script>

{#snippet detail(track: Track)}
	<span class="min-w-0 flex-1">
		<span class="block truncate font-medium">{track.title}</span>
		<span class="block truncate text-xs text-ink-muted">
			{track.artist ?? ''}{#if track.catalogue}{track.artist ? ' · ' : ''}No audio yet{/if}
		</span>
	</span>
	<span class="w-12 shrink-0 text-right text-xs text-ink-muted tabular-nums">
		{track.durationSeconds ? formatDuration(track.durationSeconds) : ''}
	</span>
{/snippet}

<div class="flex flex-col gap-5">
	<p class="sr-only" role="status" aria-live="polite" data-testid="album-tracks-announcer">
		{#key announced}{announcement}{/key}
	</p>

	<div>
		<h3 id="{uid}-order" class="text-sm font-semibold">Tracks ({rows.length})</h3>
		{#if rows.length === 0}
			<p class="mt-2 text-sm text-ink-muted">No tracks. Add some below.</p>
		{:else}
			<ol class="mt-2 flex flex-col gap-1" aria-labelledby="{uid}-order">
				{#each rows as track, index (track.id)}
					<li
						class="flex items-center gap-2 rounded-md px-2 py-1 ring-1 ring-line {track.catalogue
							? 'border border-dashed border-line'
							: 'bg-surface'} {over === index && dragging !== index ? 'bg-accent-soft' : ''}"
						ondragover={(event) => dragOver(event, index)}
						ondrop={(event) => drop(event, index)}
						data-testid="album-edit-row"
					>
						<span
							class="hit cursor-grab text-ink-muted"
							draggable="true"
							role="presentation"
							title="Drag to reorder"
							ondragstart={(event) => dragStart(event, index)}
							ondragend={endDrag}
							data-testid="drag-handle"
						>
							<Icon name="grip" class="h-5 w-5" />
						</span>
						<span class="w-6 shrink-0 text-right text-sm text-ink-muted tabular-nums">
							{index + 1}
						</span>
						{@render detail(track)}
						<button
							type="button"
							id="{uid}-{track.id}-up"
							class="hit rounded-full text-ink-muted hover:bg-canvas hover:text-ink disabled:opacity-40"
							aria-label="Move {track.title} up"
							disabled={index === 0}
							onclick={() => step(index, -1)}
						>
							<Icon name="up" class="h-4 w-4" />
						</button>
						<button
							type="button"
							id="{uid}-{track.id}-down"
							class="hit rounded-full text-ink-muted hover:bg-canvas hover:text-ink disabled:opacity-40"
							aria-label="Move {track.title} down"
							disabled={index === rows.length - 1}
							onclick={() => step(index, 1)}
						>
							<Icon name="down" class="h-4 w-4" />
						</button>
						<button
							type="button"
							class="hit rounded-full text-ink-muted hover:bg-canvas hover:text-danger"
							aria-label="Remove {track.title}"
							onclick={() => remove(index)}
						>
							<Icon name="close" class="h-4 w-4" />
						</button>
					</li>
				{/each}
			</ol>
			<p class="mt-2 text-xs text-ink-muted">
				Drag a row by its handle, or use the arrows, to reorder. Nothing changes until you save. A
				track without audio that you remove is deleted on save.
			</p>
		{/if}
	</div>

	{#if offeredSelection.length > 0}
		<div>
			<h3 id="{uid}-selection" class="text-sm font-semibold">
				Your selection ({offeredSelection.length})
			</h3>
			<ul class="mt-2 flex flex-col gap-1" aria-labelledby="{uid}-selection">
				{#each offeredSelection as track (track.id)}
					<li class="flex items-center gap-2 rounded-md px-2 py-1 ring-1 ring-line">
						{@render detail(track)}
						<button
							type="button"
							class="btn-quiet"
							aria-label="Add {track.title}"
							onclick={() => add(track)}
						>
							Add
						</button>
					</li>
				{/each}
			</ul>
		</div>
	{/if}

	<div>
		<label for="{uid}-search" class="text-sm font-semibold">Search all tracks to add</label>
		<input
			id="{uid}-search"
			type="search"
			class="mt-1 block w-full rounded-md border-line text-sm focus:border-accent focus:ring-accent"
			placeholder="Title, artist, tune…"
			bind:value={query}
			oninput={search}
		/>
		{#if searchFailed}
			<p role="alert" class="mt-2 text-sm text-danger">The search failed. Try again.</p>
		{:else if searched && searched === query.trim()}
			{#if offeredFound.length === 0}
				<p class="mt-2 text-sm text-ink-muted" role="status">No other track matches.</p>
			{:else}
				<ul class="mt-2 flex flex-col gap-1" aria-label="Search results">
					{#each offeredFound as track (track.id)}
						<li class="flex items-center gap-2 rounded-md px-2 py-1 ring-1 ring-line">
							{@render detail(track)}
							<button
								type="button"
								class="btn-quiet"
								aria-label="Add {track.title}"
								onclick={() => add(track)}
							>
								Add
							</button>
						</li>
					{/each}
				</ul>
			{/if}
		{/if}
		<p class="mt-2 text-xs text-ink-muted">
			A track that is on another album moves here when you save.
		</p>
	</div>
</div>
