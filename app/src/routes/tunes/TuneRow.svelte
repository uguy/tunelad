<script lang="ts">
	import { resolve } from '$app/paths';
	import { abcPlayer } from '#lib/abcPlayer.svelte.js';
	import AbcPlayButton from '#lib/ui/AbcPlayButton.svelte';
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

<li
	class="grid items-center gap-x-3 rounded-md px-2 transition-colors hover:bg-surface {compact
		? 'min-h-9 [grid-template-columns:var(--cols)]'
		: 'grid-cols-[auto_minmax(0,1fr)] py-2'}"
	data-testid="tune-row"
>
	<AbcPlayButton
		label={tune.name}
		soundKey={key}
		abcs={() => [tune.abc]}
		unavailable={tune.abc ? undefined : 'no transcription yet'}
		{compact}
	/>
	{#if compact}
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
		<p class="truncate text-sm text-ink-muted" data-testid="tune-key">{tune.key ?? '—'}</p>
		{#if showCount}<p class="text-sm text-ink-muted tabular-nums" data-testid="tune-tracks">
				{heard ?? '—'}
			</p>{/if}
	{:else}
		<div class="min-w-0 leading-tight">
			<h2 class="line-clamp-2 text-base font-semibold break-words">
				<a
					href={resolve('/tunes/[id]', { id: tune.id })}
					class="hover:underline"
					data-testid="tune-name"
				>
					{tune.name}
				</a>
			</h2>
			<p class="truncate text-sm text-ink-muted" data-testid="tune-meta">
				<span class="capitalize">{tune.danceType}</span>{#if tune.key}
					<span aria-hidden="true" class="mx-1">·</span>{tune.key}{/if}{#if heard !== null}
					<span aria-hidden="true" class="mx-1">·</span>{heard}{/if}
			</p>
		</div>
	{/if}
</li>
{#if abcPlayer.failure?.key === `tune:${tune.id}`}
	<li role="alert" class="px-2 pb-2 text-sm text-danger">{abcPlayer.failure.message}</li>
{/if}
