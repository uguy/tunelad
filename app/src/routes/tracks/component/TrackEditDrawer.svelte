<script lang="ts">
	import { untrack } from 'svelte';
	import { AlbumService, isBy } from '#lib/albums.svelte.js';
	import ArtistService from '#lib/artists.js';
	import { formatOffset } from '#lib/offset.js';
	import Drawer from '#lib/ui/Drawer.svelte';
	import SuggestInput from '#lib/ui/SuggestInput.svelte';
	import PerformanceFields from '../PerformanceFields.svelte';
	import { checkPerformance, toInput, type PerformanceForm } from '../Performances.js';
	import { tuneName } from '../rows.js';
	import TrackService, { type Track } from '../Tracks.js';

	interface Props {
		track: Track;
		/** The track whole (its Performances), once fetched: the Performances' fields appear when it is there. */
		detail?: Track;
		/** Called with the track as the server now has it, once saved. */
		onupdated: (track: Track) => void;
		/** Called once the drawer has closed, saved or not, for the row to take back the focus. */
		onclose: () => void;
	}

	let { track, detail, onupdated, onclose }: Props = $props();

	const trackService = new TrackService();
	const albumService = new AlbumService();
	const artistService = new ArtistService();

	let open = $state(true);
	let form = $state(
		untrack(() => ({
			title: track.title ?? '',
			description: track.description ?? '',
			artist: track.artist ?? '',
			album: track.album ?? ''
		}))
	);
	/** The description is behind a link, unless the track has one. */
	let describing = $state(untrack(() => !!track.description));
	let performanceForms = $state<PerformanceForm[]>([]);
	/** Set once, when the track whole arrives: what is typed meanwhile is not overwritten. */
	let formsLoaded = false;
	let saving = $state(false);
	let error = $state('');

	function formOf(whole: Track): PerformanceForm[] {
		return (whole.performances ?? []).map((performance) => ({
			start: performance.startOffsetSeconds > 0 ? formatOffset(performance.startOffsetSeconds) : '',
			key: performance.key ?? '',
			notes: performance.notes ?? '',
			abc: performance.abc ?? '',
			identification: performance.identification
		}));
	}

	$effect(() => {
		if (detail && !formsLoaded) {
			formsLoaded = true;
			performanceForms = formOf(detail);
		}
	});

	/** The Albums of the typed Artist that match what is typed in the Album field; any Album matching when no Artist. */
	async function suggestAlbums(typed: string): Promise<string[]> {
		const artist = form.artist.trim();
		const page = await albumService.search(typed.trim() || artist);
		return page.items.filter((album) => !artist || isBy(album, artist)).map((album) => album.title);
	}

	async function save(event: SubmitEvent) {
		event.preventDefault();
		const invalid = performanceForms.map(checkPerformance).find(Boolean);
		if (invalid) {
			error = invalid;
			return;
		}
		saving = true;
		error = '';
		try {
			const updated = await trackService.update(track.id, {
				title: form.title,
				// An empty field clears the description, artist or album
				description: form.description || null,
				artist: form.artist || null,
				album: form.album || null,
				performances: performanceForms.length ? performanceForms.map(toInput) : undefined
			});
			open = false;
			onupdated(updated);
		} catch (e) {
			error = (e as Error).message;
		} finally {
			saving = false;
		}
	}

	const inputClass =
		'mt-1 block w-full rounded-md border-line text-sm focus:border-accent focus:ring-accent';
</script>

<Drawer bind:open title="Edit track" {onclose}>
	<form class="space-y-4" aria-label="edit track {track.title}" onsubmit={save}>
		<label class="block text-sm font-medium">
			Title <input class={inputClass} required bind:value={form.title} />
		</label>
		<div class="grid gap-3 sm:grid-cols-2">
			<label class="block text-sm font-medium">
				Artist
				<SuggestInput
					class={inputClass}
					maxlength={200}
					suggest={(typed) => artistService.suggest(typed)}
					bind:value={form.artist}
				/>
			</label>
			<label class="block text-sm font-medium">
				Album
				<SuggestInput
					class={inputClass}
					maxlength={200}
					suggest={suggestAlbums}
					bind:value={form.album}
				/>
			</label>
		</div>
		<div class="flex flex-wrap items-center gap-x-2 gap-y-1 text-sm">
			{#if !describing}
				<button
					type="button"
					class="hit font-medium text-accent-ink hover:underline"
					onclick={() => (describing = true)}
				>
					Add a description
				</button>
			{/if}
			{#if (track.tags ?? []).length}
				<span class="text-ink-muted">
					tags:
					{#each track.tags ?? [] as tag (tag)}
						<span class="ml-1 rounded-full bg-chip px-2 py-0.5 text-xs">#{tag}</span>
					{/each}
				</span>
			{/if}
		</div>
		{#if describing}
			<label class="block text-sm font-medium">
				Description
				<textarea class={inputClass} rows="3" bind:value={form.description}></textarea>
			</label>
		{/if}
		{#if performanceForms.length}
			<div class="space-y-2">
				<h3 class="text-sm font-semibold">Tunes in this track</h3>
				<PerformanceFields
					collapsed
					names={(detail?.performances ?? []).map(tuneName)}
					bind:values={performanceForms}
				/>
			</div>
		{/if}
		{#if error}
			<p role="alert" class="text-sm text-danger">{error}</p>
		{/if}
		<div class="flex gap-2">
			<button type="submit" class="btn-accent" disabled={saving}>Save</button>
			<button type="button" class="btn-quiet" onclick={() => (open = false)}>Cancel</button>
		</div>
	</form>
</Drawer>
