<script lang="ts">
	import { untrack } from 'svelte';
	import AbcViewer from '#lib/AbcViewer.svelte';
	import IdentificationBadge from './IdentificationBadge.svelte';
	import { MAX_ABC, MAX_KEY, MAX_NOTES, type PerformanceForm } from './Performances.js';

	interface Props {
		/** The names of the tunes, in order: one group of fields each. */
		names: string[];
		/** One form per tune. */
		values: PerformanceForm[];
		/**
		 * Calm layout: only the start shows, and the key, notes and transcription sit under "Details", open for a tune
		 * whose fields hold a value when the form is shown (and left as the user sets it after), with a live preview of
		 * the transcription.
		 */
		collapsed?: boolean;
	}

	let { names, values = $bindable(), collapsed = false }: Props = $props();

	const filled = (form: PerformanceForm) => !!(form.key || form.notes || form.abc);
	/** Which tunes' Details are open: decided once, from the values the form starts with, so typing never closes one. */
	let detailsOpen = $state(untrack(() => values.map(filled)));

	const inputClass =
		'mt-1 block w-full rounded-md border-line text-sm focus:border-accent focus:ring-accent';
</script>

{#each names as name, i (i)}
	{#if values[i]}
		<fieldset class="space-y-3 rounded-md border border-line p-3">
			<legend class="px-1 text-sm font-semibold">
				<span class="text-ink-muted tabular-nums">{i + 1}.</span>
				{name}
				<IdentificationBadge state={values[i].identification} />
			</legend>
			{#snippet start()}
				<label class="block text-sm font-medium">
					Starts at <span class="font-normal text-ink-muted">(m:ss)</span>
					<input
						class={inputClass}
						inputmode="decimal"
						autocomplete="off"
						placeholder="0:00"
						bind:value={values[i].start}
					/>
				</label>
			{/snippet}
			{#snippet key()}
				<label class="block text-sm font-medium">
					Key
					<input
						class={inputClass}
						maxlength={MAX_KEY}
						autocomplete="off"
						placeholder="Em"
						bind:value={values[i].key}
					/>
				</label>
			{/snippet}
			{#snippet notes()}
				<label class="block text-sm font-medium">
					Notes
					<textarea class={inputClass} rows="2" maxlength={MAX_NOTES} bind:value={values[i].notes}
					></textarea>
				</label>
			{/snippet}
			{#snippet abc()}
				<label class="block text-sm font-medium">
					Transcription <span class="font-normal text-ink-muted">(ABC notation, optional)</span>
					<textarea
						class="{inputClass} font-mono"
						rows="4"
						maxlength={MAX_ABC}
						spellcheck="false"
						autocapitalize="off"
						bind:value={values[i].abc}></textarea>
				</label>
			{/snippet}
			{#if collapsed}
				{@render start()}
				<details
					class="group"
					open={detailsOpen[i]}
					ontoggle={(event) => (detailsOpen[i] = event.currentTarget.open)}
				>
					<summary
						class="hit cursor-pointer justify-start gap-2 text-sm font-medium text-accent-ink focus-visible:outline-2 focus-visible:outline-accent"
					>
						Details
						<span class="text-xs font-normal text-ink-muted">key, notes, ABC</span>
					</summary>
					<div class="mt-2 space-y-3 rounded-md border border-line p-3">
						<div class="grid gap-3 sm:grid-cols-2">
							{@render key()}
							{@render notes()}
						</div>
						{@render abc()}
						{#if values[i].abc.trim()}
							<AbcViewer abc={values[i].abc} title={name} />
						{/if}
					</div>
				</details>
			{:else}
				<div class="grid gap-3 sm:grid-cols-2">
					{@render start()}
					{@render key()}
				</div>
				{@render notes()}
				{@render abc()}
			{/if}
		</fieldset>
	{/if}
{/each}
