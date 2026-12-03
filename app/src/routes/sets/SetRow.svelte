<script lang="ts">
	import { resolve } from '$app/paths';
	import { abcPlayer } from '#lib/abcPlayer.svelte.js';
	import AbcPlayButton from '#lib/ui/AbcPlayButton.svelte';
	import { tracksHeard } from '#lib/heard.js';
	import TuneService from '../tunes/Tunes.js';
	import { setTitle, type TuneSet } from './Sets.js';

	let {
		set,
		compact,
		showCount,
		count
	}: { set: TuneSet; compact: boolean; showCount: boolean; count?: number } = $props();

	const tunes = new TuneService();
	const key = $derived(`set:${set.id}`);
	const title = $derived(setTitle(set));
	const heard = $derived(tracksHeard(count));
	const dances = $derived(
		set.tunes
			.map((tune) => tune.danceType)
			.filter((type, i, all) => all.indexOf(type) === i)
			.join(' · ')
	);

	/** The Set lists no transcription: its Tunes are read whole, in order, a Tune that cannot be read being skipped. */
	function transcriptions() {
		return Promise.all(
			set.tunes.map((tune) =>
				tunes
					.findOne(tune.id)
					.then((found) => found?.abc)
					.catch(() => null)
			)
		);
	}
</script>

{#snippet names()}
	<span data-testid="set-tunes">
		{#each set.tunes as tune, i (i)}
			<a href={resolve('/tunes/[id]', { id: tune.id })} class="relative hover:underline">
				{tune.name}
			</a>{#if i < set.tunes.length - 1}<span aria-hidden="true" class="mx-1">·</span>{/if}
		{/each}
	</span>
{/snippet}

<li
	class="relative grid items-center gap-x-3 rounded-md px-2 transition-colors hover:bg-surface {compact
		? 'min-h-9 [grid-template-columns:var(--cols)]'
		: 'grid-cols-[auto_minmax(0,1fr)] py-2'}"
	data-testid="set-row"
>
	<!-- The whole row opens the set; the tune links and the play button sit above it, as anchors cannot nest. -->
	<a
		href={resolve('/sets/[id]', { id: set.id })}
		class="absolute inset-0 rounded-md"
		aria-label="open the set {title}"
	></a>
	<span class="relative">
		<AbcPlayButton label="the set {title}" soundKey={key} abcs={transcriptions} {compact} />
	</span>
	{#if compact}
		<h2 class="min-w-0 truncate text-sm font-medium">{@render names()}</h2>
		<p class="truncate text-sm text-ink-muted capitalize" data-testid="set-dances">{dances}</p>
		{#if showCount}
			<p class="text-sm text-ink-muted tabular-nums" data-testid="set-tracks">{heard ?? '—'}</p>
		{/if}
	{:else}
		<div class="min-w-0 leading-tight">
			<h2 class="line-clamp-2 text-base font-semibold break-words">{@render names()}</h2>
			<p class="truncate text-sm text-ink-muted" data-testid="set-meta">
				<span class="capitalize">{dances}</span>{#if heard !== null}<span
						aria-hidden="true"
						class="mx-1"
					>
						·
					</span>{heard}{/if}
			</p>
		</div>
	{/if}
</li>
{#if abcPlayer.failure?.key === key}
	<li role="alert" class="px-2 pb-2 text-sm text-danger">{abcPlayer.failure.message}</li>
{/if}
