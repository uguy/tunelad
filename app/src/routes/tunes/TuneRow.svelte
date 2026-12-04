<script lang="ts">
	import { resolve } from '$app/paths';
	import { abcPlayer } from '#lib/abcPlayer.svelte.js';
	import AbcPlayButton from '#lib/ui/AbcPlayButton.svelte';
	import { artworkInitials } from '#lib/artwork.js';
	import { formatKey } from '#lib/keys.js';
	import { tracksHeard } from '#lib/heard.js';
	import type { Tune } from './Tunes.js';

	let {
		tune,
		compact,
		showCount,
		count
	}: { tune: Tune; compact: boolean; showCount: boolean; count?: number } = $props();

	const key = $derived(`tune:${tune.id}`);
	const heard = $derived(tracksHeard(count));
</script>

{#if compact}
	<li
		class="grid min-h-9 items-center gap-x-3 rounded-md px-2 transition-colors hover:bg-surface [grid-template-columns:var(--cols)]"
		data-testid="tune-row"
	>
		<AbcPlayButton
			label={tune.name}
			soundKey={key}
			abcs={() => [tune.abc]}
			unavailable={tune.abc ? undefined : 'no transcription yet'}
			compact
		/>
		<h2 class="min-w-0 truncate text-sm font-medium">
			<a
				href={resolve('/tunes/[id]', { id: tune.id })}
				class="hover:underline"
				data-testid="tune-name"
			>
				{tune.name}
			</a>
		</h2>
		<p class="truncate text-sm text-ink-muted capitalize" data-testid="tune-dance">
			{tune.danceType}
		</p>
		<p class="truncate text-sm text-ink-muted" data-testid="tune-key">
			{tune.key ? formatKey(tune.key) : '—'}
		</p>
		{#if showCount}<p class="text-sm text-ink-muted tabular-nums" data-testid="tune-tracks">
				{heard ?? '—'}
			</p>{/if}
	</li>
{:else}
	<!-- A card like an Album's: the generated cover, the play button on it, the name and what is known below -->
	<li
		class="group/card relative rounded-md p-2 transition-colors focus-within:bg-surface hover:bg-surface"
		data-testid="tune-row"
	>
		<div class="relative">
			<div
				class="flex aspect-square items-center justify-center overflow-hidden rounded-md bg-nested text-4xl font-bold text-ink-muted"
				aria-hidden="true"
			>
				{artworkInitials(tune.name)}
			</div>
			<span
				class="absolute right-2 bottom-2 z-10 transition-opacity focus-within:opacity-100 pointer-coarse:opacity-100 {abcPlayer.isPlaying(
					key
				) || abcPlayer.isStarting(key)
					? 'opacity-100'
					: 'opacity-0 group-focus-within/card:opacity-100 group-hover/card:opacity-100'}"
			>
				<AbcPlayButton
					label={tune.name}
					soundKey={key}
					abcs={() => [tune.abc]}
					unavailable={tune.abc ? undefined : 'no transcription yet'}
				/>
			</span>
		</div>
		<h2 class="mt-2 min-w-0 truncate text-base font-semibold">
			<a
				href={resolve('/tunes/[id]', { id: tune.id })}
				class="after:absolute after:inset-0 after:content-['']"
				data-testid="tune-name"
				title={tune.name}
			>
				{tune.name}
			</a>
		</h2>
		<p class="truncate text-sm text-ink-muted" data-testid="tune-meta">
			<span class="capitalize">{tune.danceType}</span>{#if tune.key}
				<span aria-hidden="true" class="mx-1">·</span>{formatKey(tune.key)}{/if}{#if heard !== null}
				<span aria-hidden="true" class="mx-1">·</span>{heard}{/if}
		</p>
	</li>
{/if}
{#if abcPlayer.failure?.key === `tune:${tune.id}`}
	<li role="alert" class="col-span-full px-2 pb-2 text-sm text-danger">
		{abcPlayer.failure.message}
	</li>
{/if}
