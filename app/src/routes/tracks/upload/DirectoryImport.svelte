<script lang="ts">
	import { resolve } from '$app/paths';
	import { AlbumService } from '#lib/albums.svelte.js';
	import ArtistService from '#lib/artists.js';
	import {
		ImportQueue,
		type ImportGroup,
		type ImportItem,
		type ImportStatus
	} from '#lib/importQueue.svelte.js';
	import SuggestInput from '#lib/ui/SuggestInput.svelte';

	const queue = new ImportQueue();
	const artistService = new ArtistService();
	const albumService = new AlbumService();

	const field =
		'mt-1 block w-full rounded-md border-line bg-canvas text-sm focus:border-accent focus:ring-accent';
	/** An item's or group's field: dashed while it only shows what it inherits. */
	const inline = (own: string) =>
		`block w-full min-w-0 rounded-md bg-canvas text-sm placeholder:text-ink-muted read-only:text-ink-muted focus:border-accent focus:ring-accent ${own.trim() ? 'border-line' : 'border-dashed border-line'}`;

	async function albumTitles(typed: string): Promise<string[]> {
		const page = await albumService.search(typed.trim());
		return [...new Set(page.items.map((album) => album.title))].slice(0, 8);
	}

	function groupFilled(group: ImportGroup) {
		const suggestion = group.suggestion;
		return !suggestion || (group.artist === suggestion.artist && group.album === suggestion.album);
	}

	function useGroupSuggestion(group: ImportGroup) {
		const suggestion = group.suggestion;
		if (!suggestion) return;
		if (suggestion.artist) group.artist = suggestion.artist;
		group.album = suggestion.album;
	}

	const waiting = $derived(queue.items.filter((item) => item.status === 'waiting').length);

	const STATUS: Record<ImportStatus, string> = {
		waiting: 'Waiting',
		uploading: 'Uploading',
		done: 'Done',
		cancelled: 'Cancelled',
		failed: 'Failed',
		rejected: 'Rejected',
		duplicate: 'Skipped as a duplicate'
	};

	function choose(event: Event) {
		const input = event.currentTarget as HTMLInputElement;
		if (input.files?.length) queue.add(Array.from(input.files));
		// So that choosing the same directory again is noticed
		input.value = '';
	}

	function trackLink(item: ImportItem) {
		return resolve(`/tracks?play=${encodeURIComponent(item.existingTrackId ?? '')}`);
	}
</script>

<section class="card space-y-4 p-6" aria-labelledby="import-heading">
	<div>
		<h2 id="import-heading" class="text-lg font-semibold">Import a directory</h2>
		<p class="mt-1 text-sm text-ink-muted">
			Every audio file of the directory, subfolders included, is uploaded one after the other once
			you press Import. Artist and Album are optional: what you leave empty is read from the tags of
			the file, then from the name of its folder.
		</p>
	</div>

	<label class="block text-sm font-medium">
		Directory to import
		<input
			class="mt-2 block w-full rounded-md border border-dashed border-line bg-canvas p-4 text-sm text-ink-muted file:mr-4 file:rounded-full file:border-0 file:bg-accent-strong file:px-4 file:py-2 file:text-sm file:font-semibold file:text-on-accent hover:file:bg-accent-deep"
			name="directory"
			type="file"
			webkitdirectory
			onchange={choose}
		/>
	</label>

	<div class="space-y-3">
		<h3 class="text-sm font-semibold">Apply to every file</h3>
		<div class="grid gap-3 sm:grid-cols-2">
			<label class="block text-sm font-medium">
				Artist
				<SuggestInput
					class={field}
					name="batchArtist"
					maxlength={200}
					readonly={queue.started}
					suggest={(typed) => artistService.suggest(typed)}
					bind:value={queue.artist}
				/>
			</label>
			<label class="block text-sm font-medium">
				Album
				<SuggestInput
					class={field}
					name="batchAlbum"
					maxlength={200}
					readonly={queue.started}
					suggest={albumTitles}
					bind:value={queue.album}
				/>
			</label>
		</div>
		{#if queue.suggestion && (queue.suggestion.artist !== queue.artist || queue.suggestion.album !== queue.album)}
			<p class="text-sm text-ink-muted">
				Guessed from the folder name &ldquo;{queue.directory}&rdquo;.
				<button
					type="button"
					class="font-semibold text-accent-ink underline"
					disabled={queue.started}
					onclick={() => queue.useSuggestion()}
				>
					Use it
				</button>
			</p>
		{/if}
		<label class="flex items-center gap-2 text-sm">
			<input
				type="checkbox"
				class="rounded border-line text-accent-strong focus:ring-accent"
				bind:checked={queue.sessionRecording}
			/>
			These are Session recordings
		</label>
	</div>

	<!-- Always present, so that a screen reader announces the progress of the queue -->
	<div aria-live="polite" class="text-sm text-ink-muted">
		{queue.summary}
		{#if queue.ignored > 0}
			<p>
				{queue.ignored}
				{queue.ignored === 1 ? 'file was' : 'files were'} ignored: not audio.
			</p>
		{/if}
	</div>

	{#if queue.items.length > 0}
		<div class="space-y-4">
			{#each queue.sections as { group, items } (group.key)}
				<div class="rounded-md border border-line">
					{#if group.name}
						<div
							class="grid items-center gap-2 border-b border-line bg-nested px-3 py-2 sm:grid-cols-[1fr_1fr_1fr]"
							role="group"
							aria-label="Folder {group.name}"
						>
							<h3 class="min-w-0 break-all text-sm font-semibold">{group.name}/</h3>
							<input
								class={inline(group.artist)}
								aria-label="Artist of folder {group.name}"
								placeholder={queue.artist.trim() || 'Artist for the folder'}
								maxlength={200}
								readonly={queue.started}
								bind:value={group.artist}
							/>
							<input
								class={inline(group.album)}
								aria-label="Album of folder {group.name}"
								placeholder={queue.album.trim() || 'Album for the folder'}
								maxlength={200}
								readonly={queue.started}
								bind:value={group.album}
							/>
							{#if !groupFilled(group)}
								<button
									type="button"
									class="btn-quiet sm:col-start-2 sm:justify-self-start"
									disabled={queue.started}
									onclick={() => useGroupSuggestion(group)}
								>
									Use the folder name
								</button>
							{/if}
						</div>
					{/if}
					<ul
						class="divide-y divide-line"
						aria-label={group.name ? `import queue: ${group.name}` : 'import queue'}
					>
						{#each items as item (item.id)}
							{@render row(item)}
						{/each}
					</ul>
				</div>
			{/each}
		</div>
		<div class="flex flex-wrap gap-2">
			<button
				type="button"
				class="btn-accent"
				disabled={queue.started || waiting === 0}
				onclick={() => queue.start()}
			>
				Import {waiting}
				{waiting === 1 ? 'file' : 'files'}
			</button>
			<button type="button" class="btn-quiet" disabled={queue.busy} onclick={() => queue.clear()}>
				Clear the list
			</button>
			<a href={resolve('/tracks')} class="btn-quiet">Back to tracks</a>
		</div>
	{/if}
</section>

{#snippet row(item: ImportItem)}
	<li class="space-y-2 px-3 py-3" data-status={item.status}>
		<div class="grid items-center gap-2 sm:grid-cols-[1fr_1fr_1fr]">
			<span class="min-w-0 break-all font-medium">{item.label}</span>
			<input
				class={inline(item.artist)}
				aria-label="Artist of {item.file.name}"
				placeholder={queue.inherited(item, 'artist') || 'Artist'}
				maxlength={200}
				readonly={item.locked}
				bind:value={item.artist}
			/>
			<input
				class={inline(item.album)}
				aria-label="Album of {item.file.name}"
				placeholder={queue.inherited(item, 'album') || 'Album'}
				maxlength={200}
				readonly={item.locked}
				bind:value={item.album}
			/>
		</div>
		<p class="text-sm text-ink-muted">
			{STATUS[item.status]}
			{#if item.albumPosition}
				<span class="ml-2 text-ink">Added to the Album&rsquo;s track {item.albumPosition}</span>
			{/if}
		</p>

		{#if item.status === 'uploading'}
			<div class="flex items-center gap-3">
				<progress
					class="import-progress h-2 w-full overflow-hidden rounded-full"
					max="1"
					value={item.progress}
					aria-label="progress of {item.file.name}"
				></progress>
				<span class="w-10 text-right text-sm tabular-nums">
					{Math.round(item.progress * 100)}%
				</span>
			</div>
		{/if}

		{#if item.status === 'rejected' || item.status === 'failed'}
			<p class="rounded-md bg-danger-soft px-3 py-2 text-sm text-danger">{item.message}</p>
		{/if}

		{#if item.status === 'duplicate'}
			<p class="rounded-md bg-nested px-3 py-2 text-sm">
				A track with the same audio exists.
				{#if item.existingTrackId}
					<a
						href={trackLink(item)}
						class="font-medium text-accent-ink underline"
						aria-label="see the existing track of {item.file.name}"
					>
						See it
					</a>
				{/if}
			</p>
		{/if}

		<div class="flex flex-wrap items-center gap-3">
			<label class="flex items-center gap-2 text-sm">
				<input
					type="checkbox"
					class="rounded border-line text-accent-strong focus:ring-accent"
					checked={queue.isSession(item)}
					disabled={item.status === 'done' || item.status === 'rejected'}
					aria-label="Session recording: {item.file.name}"
					onchange={(event) => queue.setSession(item, event.currentTarget.checked)}
				/>
				Session recording
			</label>
			{#if item.status === 'waiting' || item.status === 'uploading'}
				<button
					type="button"
					class="btn-quiet"
					aria-label="Cancel {item.file.name}"
					onclick={() => queue.cancel(item)}
				>
					Cancel
				</button>
			{/if}
			{#if item.status === 'cancelled' || item.status === 'failed'}
				<button
					type="button"
					class="btn-quiet"
					aria-label="Retry {item.file.name}"
					onclick={() => queue.retry(item)}
				>
					Retry
				</button>
			{/if}
			{#if item.status === 'duplicate'}
				<button
					type="button"
					class="btn-quiet"
					aria-label="Upload {item.file.name} anyway"
					onclick={() => queue.uploadAnyway(item)}
				>
					Upload anyway
				</button>
			{/if}
		</div>
	</li>
{/snippet}

<style>
	.import-progress {
		appearance: none;
		background-color: var(--color-line);
	}
	.import-progress::-webkit-progress-bar {
		background-color: var(--color-line);
	}
	.import-progress::-webkit-progress-value {
		background-color: var(--color-accent);
	}
	.import-progress::-moz-progress-bar {
		background-color: var(--color-accent);
	}
</style>
