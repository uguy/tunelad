<script lang="ts">
	import { onDestroy, untrack } from 'svelte';
	import { AlbumError, AlbumService, type Album } from '#lib/albums.svelte.js';
	import { albumMessage } from '#lib/enrichment.js';
	import { trackSelection } from '#lib/selection.svelte.js';
	import Dialog from '#lib/ui/Dialog.svelte';
	import FoundBy from '#lib/ui/FoundBy.svelte';
	import SearchTheNet from '#lib/ui/SearchTheNet.svelte';
	import type { Track } from '../tracks/Tracks.js';
	import AlbumCover from './AlbumCover.svelte';
	import AlbumTracksEditor from './AlbumTracksEditor.svelte';

	interface Props {
		/** The Album whole, with its Tracks in order. */
		album: Album;
		/** The tab to open on: "Edit album" asks for the details, "Add tracks" for the Tracks. */
		tab?: 'details' | 'tracks';
		/** Something was saved: the page reads the Album again. `coverChanged` tells to bypass the browser's cached image. */
		onsaved: (coverChanged: boolean) => void;
		/** The Album was deleted. */
		ondeleted: () => void;
		/** The dialog has closed, whatever closed it. */
		onclose: () => void;
	}

	let { album, tab = 'details', onsaved, ondeleted, onclose }: Props = $props();

	const service = new AlbumService();
	const uid = $props.id();
	/** The Album as it is saved: "Search the net" moves it on, for what the Account has not changed. */
	let initial = $state.raw(untrack(() => album));

	let open = $state(true);
	let current = $state<'details' | 'tracks'>(untrack(() => tab));

	let form = $state(
		untrack(() => ({
			title: initial.title,
			artist: initial.artist,
			releaseDate: initial.releaseDate ?? '',
			description: initial.description ?? ''
		}))
	);
	let rows = $state.raw<Track[]>(untrack(() => [...(initial.tracks ?? [])]));

	/** The cover chosen with "Change cover", sent on Save; `removeCover` asks for the generated gradient instead. */
	let newCover = $state.raw<File | null>(null);
	let removeCover = $state(false);
	let previewUrl = $state<string | null>(null);
	let fileInput: HTMLInputElement | undefined = $state();

	let saving = $state(false);
	let titleError = $state('');
	let artistError = $state('');
	let error = $state('');
	/** What a failed Save already applied, which a second try does not send again. */
	const applied = { details: false, tracks: false, cover: false };

	let confirming = $state(false);
	let deleting = $state(false);
	let confirmHeading: HTMLElement | undefined = $state();

	onDestroy(() => {
		if (previewUrl) URL.revokeObjectURL(previewUrl);
	});

	const shownCover = $derived({
		id: initial.id,
		coverUrl: previewUrl ?? (removeCover ? null : initial.coverUrl)
	});
	const hasCover = $derived(previewUrl !== null || (!removeCover && !!initial.coverUrl));

	function chooseCover(event: Event) {
		const file = (event.currentTarget as HTMLInputElement).files?.[0];
		if (!file) return;
		if (previewUrl) URL.revokeObjectURL(previewUrl);
		newCover = file;
		removeCover = false;
		previewUrl = URL.createObjectURL(file);
	}

	function dropCover() {
		if (previewUrl) URL.revokeObjectURL(previewUrl);
		previewUrl = null;
		newCover = null;
		removeCover = true;
		if (fileInput) fileInput.value = '';
	}

	/** Searches the sources, then takes what was found into what the Account has not changed: the rest is theirs. */
	async function searchTheNet(): Promise<string> {
		const summary = await service.enrich(initial.id);
		const found = await service.get(initial.id);
		if (found) {
			const before = initial;
			if (form.releaseDate === (before.releaseDate ?? ''))
				form.releaseDate = found.releaseDate ?? '';
			const rowsUntouched = sameTracks;
			const known = new Set(rows.map((row) => row.id));
			rows = rowsUntouched
				? [...(found.tracks ?? [])]
				: [...rows, ...(found.tracks ?? []).filter((t) => !known.has(t.id) && t.catalogue)];
			const coverPending = newCover !== null || removeCover;
			initial = {
				...found,
				coverUrl: coverPending
					? before.coverUrl
					: withFreshCover(found, summary.filled.includes('cover')),
				coverSource: coverPending ? before.coverSource : found.coverSource,
				// what the Account changed stays a change, whatever the server holds now
				title: before.title,
				artist: before.artist,
				description: before.description
			};
			onsaved(summary.filled.includes('cover'));
		}
		return albumMessage(summary);
	}

	/** A cover keeps its URL when it changes: a query parameter shows the new image. */
	function withFreshCover(found: Album, changed: boolean) {
		if (!found.coverUrl || !changed) return found.coverUrl;
		return `${found.coverUrl}${found.coverUrl.includes('?') ? '&' : '?'}v=${Date.now()}`;
	}

	const tabs = [
		['details', 'Name & details'],
		['tracks', 'Tracks']
	] as const;

	function tabKey(event: KeyboardEvent) {
		const keys: Record<string, 'details' | 'tracks'> = {
			ArrowLeft: 'details',
			ArrowRight: 'tracks'
		};
		const next = keys[event.key];
		if (!next) return;
		event.preventDefault();
		current = next;
		document.getElementById(`${uid}-tab-${next}`)?.focus();
	}

	const sameTracks = $derived(
		rows.length === (initial.tracks ?? []).length &&
			rows.every((row, index) => row.id === (initial.tracks ?? [])[index]?.id)
	);
	const detailsChanged = $derived(
		form.title.trim() !== initial.title ||
			form.artist.trim() !== initial.artist ||
			form.releaseDate !== (initial.releaseDate ?? '') ||
			form.description.trim() !== (initial.description ?? '')
	);

	async function save(event: SubmitEvent) {
		event.preventDefault();
		titleError = form.title.trim() ? '' : 'The album needs a title.';
		artistError = form.artist.trim() ? '' : 'The album needs an artist.';
		error = '';
		if (titleError || artistError) {
			current = 'details';
			return;
		}
		saving = true;
		let touched = applied.details || applied.tracks || applied.cover;
		try {
			if (detailsChanged && !applied.details) {
				await service.update(initial.id, form);
				applied.details = touched = true;
			}
			if (!sameTracks && !applied.tracks) {
				await service.setTracks(
					initial.id,
					rows.map((row) => row.id)
				);
				applied.tracks = touched = true;
				trackSelection.clear();
			}
			if (newCover && !applied.cover) {
				await service.setCover(initial.id, newCover);
				applied.cover = touched = true;
			} else if (removeCover && !applied.cover) {
				await service.removeCover(initial.id);
				applied.cover = touched = true;
			}
			onsaved(applied.cover);
			open = false;
		} catch (e) {
			if (touched) onsaved(applied.cover);
			fail(e);
		} finally {
			saving = false;
		}
	}

	/** A refusal of the details belongs to its field; any other is said once, whichever tab is shown. */
	function fail(e: unknown) {
		if (!applied.details && e instanceof AlbumError && (e.status === 409 || e.status === 400)) {
			current = 'details';
			if (e.status === 409) titleError = e.message;
			else error = e.message;
			return;
		}
		error = e instanceof Error ? e.message : 'The album could not be saved.';
	}

	async function ask() {
		confirming = true;
		error = '';
		await Promise.resolve();
		confirmHeading?.focus();
	}

	async function remove() {
		deleting = true;
		try {
			await service.delete(initial.id);
			ondeleted();
			open = false;
		} catch (e) {
			confirming = false;
			error = e instanceof Error ? e.message : 'The album could not be deleted.';
		} finally {
			deleting = false;
		}
	}

	const withAudio = $derived((initial.tracks ?? []).filter((track) => !track.catalogue).length);
	const withoutAudio = $derived((initial.tracks ?? []).length - withAudio);
	const plural = (n: number, word: string) => `${n} ${word}${n === 1 ? '' : 's'}`;
	/** What deleting the Album does to its Tracks: those with audio stay, Catalogue Tracks go. */
	const consequence = $derived(
		[
			withAudio > 0 ? `Its ${plural(withAudio, 'track')} stay in Tracks.` : '',
			withoutAudio > 0
				? `Its ${plural(withoutAudio, 'Catalogue Track')} (no audio yet) ${withoutAudio === 1 ? 'is' : 'are'} deleted.`
				: ''
		]
			.filter(Boolean)
			.join(' ') || 'It has no tracks.'
	);

	const inputClass =
		'mt-1 block w-full rounded-md border-line text-sm focus:border-accent focus:ring-accent';
</script>

<Dialog bind:open wide title="Edit album" {onclose}>
	{#if confirming}
		<div role="alertdialog" aria-labelledby="{uid}-confirm" aria-describedby="{uid}-consequence">
			<h3 id="{uid}-confirm" class="text-lg font-semibold" tabindex="-1" bind:this={confirmHeading}>
				Delete {initial.title}?
			</h3>
			<p id="{uid}-consequence" class="mt-2 text-sm">{consequence}</p>
			<div class="mt-4 flex gap-2">
				<button type="button" class="btn-accent" disabled={deleting} onclick={remove}>
					Delete {initial.title}
				</button>
				<button type="button" class="btn-quiet" onclick={() => (confirming = false)}>
					Keep album
				</button>
			</div>
		</div>
	{:else}
		<form
			class="flex flex-col gap-4"
			aria-label="Edit album {initial.title}"
			novalidate
			onsubmit={save}
		>
			<div role="tablist" aria-label="Album edit sections" class="flex gap-1 border-b border-line">
				{#each tabs as [key, label] (key)}
					<button
						type="button"
						role="tab"
						id="{uid}-tab-{key}"
						aria-selected={current === key}
						aria-controls="{uid}-panel-{key}"
						tabindex={current === key ? 0 : -1}
						class="hit -mb-px border-b-2 px-3 py-2 text-sm font-medium {current === key
							? 'border-accent text-ink'
							: 'border-transparent text-ink-muted hover:text-ink'}"
						onclick={() => (current = key)}
						onkeydown={tabKey}
					>
						{label}{key === 'tracks' ? ` (${rows.length})` : ''}
					</button>
				{/each}
			</div>

			<div
				role="tabpanel"
				id="{uid}-panel-details"
				aria-labelledby="{uid}-tab-details"
				hidden={current !== 'details'}
				class="flex flex-col gap-4"
			>
				<div class="flex items-end gap-4">
					<AlbumCover album={shownCover} alt="Cover of {initial.title}" class="w-28 shrink-0" />
					<div class="flex flex-wrap items-center gap-2">
						<input
							bind:this={fileInput}
							id="{uid}-cover"
							type="file"
							class="sr-only"
							accept="image/jpeg,image/png,image/webp"
							aria-label="Cover image"
							tabindex="-1"
							onchange={chooseCover}
						/>
						<button type="button" class="btn-quiet" onclick={() => fileInput?.click()}>
							Change cover
						</button>
						{#if hasCover}
							<button type="button" class="btn-quiet" onclick={dropCover}>Remove cover</button>
						{/if}
						{#if hasCover && previewUrl === null}
							<FoundBy source={initial.coverSource} />
						{/if}
					</div>
				</div>

				<label class="block text-sm font-medium">
					Title
					<input
						class={inputClass}
						required
						maxlength={200}
						bind:value={form.title}
						aria-invalid={titleError ? 'true' : undefined}
						aria-describedby={titleError ? `${uid}-title-error` : undefined}
					/>
				</label>
				{#if titleError}
					<p id="{uid}-title-error" class="-mt-3 text-sm text-danger">{titleError}</p>
				{/if}

				<div class="grid gap-3 sm:grid-cols-2">
					<div>
						<label class="block text-sm font-medium">
							Artist
							<input
								class={inputClass}
								required
								maxlength={200}
								bind:value={form.artist}
								aria-invalid={artistError ? 'true' : undefined}
								aria-describedby={artistError ? `${uid}-artist-error` : undefined}
							/>
						</label>
						{#if artistError}
							<p id="{uid}-artist-error" class="mt-1 text-sm text-danger">{artistError}</p>
						{/if}
					</div>
					<label class="block text-sm font-medium">
						<span>
							Release date
							{#if form.releaseDate === (initial.releaseDate ?? '')}
								<FoundBy source={initial.releaseDateSource} />
							{/if}
						</span>
						<input type="date" class={inputClass} bind:value={form.releaseDate} />
					</label>
				</div>

				<label class="block text-sm font-medium">
					Description (optional)
					<textarea
						class={inputClass}
						rows="4"
						placeholder="Add a line about this album…"
						bind:value={form.description}></textarea>
				</label>

				<div class="flex flex-wrap items-center gap-2">
					<SearchTheNet
						search={searchTheNet}
						unavailable={initial.artist?.trim() && initial.title?.trim()
							? ''
							: 'Give the album an artist and a title, and save, to search the net.'}
					/>
				</div>

				<p class="text-xs text-ink-muted">
					Catalogue Tracks (no audio yet) stay on the album. Attach their audio later from the album
					page.
				</p>
			</div>

			<div
				role="tabpanel"
				id="{uid}-panel-tracks"
				aria-labelledby="{uid}-tab-tracks"
				hidden={current !== 'tracks'}
			>
				<AlbumTracksEditor bind:rows selection={trackSelection} />
			</div>

			{#if error}
				<p role="alert" class="text-sm text-danger">{error}</p>
			{/if}

			<div
				class="sticky bottom-0 -mx-5 -mb-4 flex flex-wrap gap-2 border-t border-line bg-surface px-5 py-3"
			>
				<button type="submit" class="btn-accent" disabled={saving}>Save</button>
				<button type="button" class="btn-quiet" onclick={() => (open = false)}>Cancel</button>
				<button type="button" class="btn-quiet ml-auto text-danger" onclick={ask}>
					Delete album…
				</button>
			</div>
		</form>
	{/if}
</Dialog>
