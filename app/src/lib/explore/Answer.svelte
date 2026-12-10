<script lang="ts">
	import { Renderer, type ActionEvent } from '@openuidev/svelte-lang';
	import { library } from '#lib/explore/openui/library.js';
	import { followUp } from '#lib/explore/openui/actions.js';
	import type { AssistantState } from '#lib/assistant.svelte.js';
	import type { QueryTools } from '#lib/explore.svelte.js';

	let {
		assistant,
		toolProvider,
		onFollowUp
	}: {
		assistant: AssistantState;
		toolProvider: QueryTools;
		onFollowUp: (text: string) => void;
	} = $props();

	// A program is untrusted: only the follow-up asks again, every other action is ignored
	function onAction(event: ActionEvent) {
		const question = followUp(event);
		if (question) onFollowUp(question);
	}

	const status = $derived.by(() => {
		if (assistant.repairing) return 'Checking the answer…';
		switch (assistant.phase) {
			case 'queued':
				return assistant.position > 0
					? `Waiting in the queue: position ${assistant.position}.`
					: 'Waiting for the assistant…';
			case 'answering':
				return 'The assistant is answering…';
			default:
				return '';
		}
	});
	const shown = $derived(
		!assistant.repairing && assistant.program !== '' && assistant.phase !== 'fallback'
	);
</script>

<section aria-label="Answer" class="flex flex-col gap-3">
	<p class="text-sm text-ink-muted">
		<span class="sr-only">Your Question: </span>{assistant.text}
	</p>

	<div aria-live="polite" class="flex flex-wrap items-center gap-3">
		{#if status}
			<p class="text-ink-muted">{status}</p>
			<button type="button" class="btn-quiet" onclick={() => void assistant.cancel()}>
				Cancel
			</button>
		{:else if assistant.phase === 'failed' || assistant.phase === 'refused' || assistant.phase === 'cancelled' || assistant.phase === 'fallback'}
			<p
				role={assistant.phase === 'cancelled' ? undefined : 'alert'}
				class={assistant.phase === 'cancelled'
					? 'text-ink-muted'
					: 'rounded-md bg-danger-soft px-3 py-2 text-sm text-danger'}
			>
				{assistant.message}
			</p>
		{/if}
	</div>

	{#if shown}
		{#key assistant.text}
			<article aria-label="Answer to your Question" class="flex flex-col gap-4">
				<Renderer
					response={assistant.program}
					{library}
					{toolProvider}
					isStreaming={assistant.streaming}
					{onAction}
				/>
			</article>
		{/key}
	{/if}
</section>
