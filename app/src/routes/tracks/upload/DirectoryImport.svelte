<script lang="ts">
	import { resolve } from '$app/paths';
	import { ImportQueue, type ImportItem, type ImportStatus } from '#lib/importQueue.svelte.js';

	const queue = new ImportQueue();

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
			Every audio file of the directory, subfolders included, is uploaded one after the other. The
			name of its folder is kept as a hint for the album, which the tags of the file win over.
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

	<label class="flex items-center gap-2 text-sm">
		<input
			type="checkbox"
			class="rounded border-line text-accent-strong focus:ring-accent"
			bind:checked={queue.sessionRecording}
		/>
		These are Session recordings
	</label>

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
		<ul class="divide-y divide-line" aria-label="import queue">
			{#each queue.items as item (item.id)}
				<li class="space-y-2 py-3" data-status={item.status}>
					<div class="flex flex-wrap items-center justify-between gap-2">
						<span class="min-w-0 break-all font-medium">{item.label}</span>
						<span class="text-sm text-ink-muted">{STATUS[item.status]}</span>
					</div>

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
			{/each}
		</ul>
		<div class="flex gap-2">
			<button type="button" class="btn-quiet" disabled={queue.busy} onclick={() => queue.clear()}>
				Clear the list
			</button>
			<a href={resolve('/tracks')} class="btn-accent">Back to tracks</a>
		</div>
	{/if}
</section>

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
