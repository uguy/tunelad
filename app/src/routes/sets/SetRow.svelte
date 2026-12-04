<script lang="ts">
	import { resolve } from '$app/paths';
	import { abcPlayer } from '#lib/abcPlayer.svelte.js';
	import AbcPlayButton from '#lib/ui/AbcPlayButton.svelte';
	import { artworkInitials } from '#lib/artwork.js';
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

{#if compact}
	<li
		class="relative grid min-h-9 items-center gap-x-3 rounded-md px-2 transition-colors hover:bg-surface [grid-template-columns:var(--cols)]"
		data-testid="set-row"
	>
		<!-- The whole row opens the set; the tune links and the play button sit above it, as anchors cannot nest. -->
		<a
			href={resolve('/sets/[id]', { id: set.id })}
			class="absolute inset-0 rounded-md"
			aria-label="open the set {title}"
		></a>
		<span class="relative">
			<AbcPlayButton label="the set {title}" soundKey={key} abcs={transcriptions} compact />
		</span>
		<h2 class="min-w-0 truncate text-sm font-medium">{@render names()}</h2>
		<p class="truncate text-sm text-ink-muted capitalize" data-testid="set-dances">{dances}</p>
		{#if showCount}
			<p class="text-sm text-ink-muted tabular-nums" data-testid="set-tracks">{heard ?? '—'}</p>
		{/if}
	</li>
{:else}
	<!-- A card like an Album's: the generated cover with the play button on it, the tunes and what is known below -->
	<li
		class="group/card relative rounded-md p-2 transition-colors focus-within:bg-surface hover:bg-surface"
		data-testid="set-row"
	>
		<div class="relative">
			<div
				class="flex aspect-square items-center justify-center overflow-hidden rounded-md bg-nested text-4xl font-bold text-ink-muted"
				aria-hidden="true"
			>
				{artworkInitials(title)}
			</div>
			<span
				class="relative z-10 transition-opacity focus-within:opacity-100 pointer-coarse:opacity-100 {abcPlayer.isPlaying(
					key
				) || abcPlayer.isStarting(key)
					? 'opacity-100'
					: 'opacity-0 group-focus-within/card:opacity-100 group-hover/card:opacity-100'}"
			>
				<span class="absolute right-2 bottom-2">
					<AbcPlayButton label="the set {title}" soundKey={key} abcs={transcriptions} />
				</span>
			</span>
		</div>
		<!-- The whole card opens the set; the tune links and the play button sit above it, as anchors cannot nest. -->
		<a
			href={resolve('/sets/[id]', { id: set.id })}
			class="absolute inset-0 rounded-md"
			aria-label="open the set {title}"
		></a>
		<h2 class="relative mt-2 line-clamp-2 text-base font-semibold break-words">
			{@render names()}
		</h2>
		<p class="relative truncate text-sm text-ink-muted" data-testid="set-meta">
			<span class="capitalize">{dances}</span>{#if heard !== null}<span
					aria-hidden="true"
					class="mx-1"
				>
					·
				</span>{heard}{/if}
		</p>
	</li>
{/if}
{#if abcPlayer.failure?.key === key}
	<li role="alert" class="col-span-full px-2 pb-2 text-sm text-danger">
		{abcPlayer.failure.message}
	</li>
{/if}
