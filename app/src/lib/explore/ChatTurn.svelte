<script lang="ts">
	import { Renderer, type ActionEvent } from '@openuidev/svelte-lang';
	import { library } from '#lib/explore/openui/library.js';
	import { followUp } from '#lib/explore/openui/actions.js';
	import type { Turn } from '#lib/assistant.svelte.js';
	import type { QueryTools } from '#lib/explore.svelte.js';

	let {
		turn,
		toolProvider,
		onFollowUp
	}: {
		turn: Turn;
		toolProvider: QueryTools;
		onFollowUp: (text: string) => void;
	} = $props();

	// A program is untrusted: only the follow-up asks again, every other action is ignored
	function onAction(event: ActionEvent) {
		const question = followUp(event);
		if (question) onFollowUp(question);
	}

	const status = $derived.by(() => {
		if (turn.repairing) return 'Checking the answer…';
		switch (turn.phase) {
			case 'queued':
				return turn.position > 0
					? `Waiting in the queue: position ${turn.position}.`
					: 'Waiting for the assistant…';
			case 'answering':
				return 'The assistant is answering…';
			default:
				return '';
		}
	});
	const ended = $derived(
		turn.phase === 'failed' ||
			turn.phase === 'refused' ||
			turn.phase === 'cancelled' ||
			turn.phase === 'fallback'
	);
	const shown = $derived(!turn.repairing && turn.program !== '' && turn.phase !== 'fallback');
</script>

<li class="flex flex-col gap-3">
	<p class="max-w-[85%] self-end rounded-md bg-chip px-3 py-2 text-ink">
		<span class="sr-only">Your Question: </span>{turn.text}
	</p>

	{#if status}
		<div class="flex flex-wrap items-center gap-3">
			<p class="text-ink-muted">{status}</p>
			{#if turn.busy}
				<button type="button" class="btn-quiet" onclick={() => void turn.cancel()}>Cancel</button>
			{/if}
		</div>
	{:else if ended}
		<p
			role={turn.phase === 'cancelled' ? undefined : 'alert'}
			class={turn.phase === 'cancelled'
				? 'text-ink-muted'
				: 'rounded-md bg-danger-soft px-3 py-2 text-sm text-danger'}
		>
			{turn.message}
		</p>
	{/if}

	{#if shown}
		<article
			aria-label="Answer to your Question"
			aria-busy={turn.streaming}
			class="flex flex-col gap-4"
		>
			<Renderer
				response={turn.program}
				{library}
				{toolProvider}
				isStreaming={turn.streaming}
				{onAction}
			/>
		</article>
	{/if}
</li>
