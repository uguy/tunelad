<script lang="ts">
	import { onMount } from 'svelte';
	import { assistant, MAX_TURNS } from '#lib/assistant.svelte.js';
	import { MAX_QUESTION } from '#lib/explore/openui/actions.js';
	import type { QueryTools } from '#lib/explore.svelte.js';
	import ChatTurn from './ChatTurn.svelte';

	let {
		toolProvider,
		examples
	}: {
		toolProvider: QueryTools;
		examples: string[];
	} = $props();

	let value = $state('');
	let composer: HTMLInputElement | undefined = $state();
	let thread: HTMLElement | undefined = $state();
	let content: HTMLElement | undefined = $state();
	/** Whether the Account was at the bottom: only then does a new answer scroll into view. */
	let atBottom = true;

	// A modal drawer takes the focus when it opens, after this has mounted: let it, then move the focus to the composer
	onMount(() => {
		const timer = setTimeout(() => composer?.focus(), 0);
		return () => clearTimeout(timer);
	});

	function onScroll() {
		if (thread) atBottom = thread.scrollHeight - thread.scrollTop - thread.clientHeight < 24;
	}

	// An answer grows as it streams and as its queries return: follow it while the Account is at the bottom
	$effect(() => {
		if (!content || typeof ResizeObserver === 'undefined') return;
		const observer = new ResizeObserver(() => {
			if (atBottom && thread) thread.scrollTop = thread.scrollHeight;
		});
		observer.observe(content);
		return () => observer.disconnect();
	});

	function send(text: string) {
		if (text.trim() === '' || assistant.busy) return;
		atBottom = true;
		void assistant.ask(text);
	}

	function submit(event: SubmitEvent) {
		event.preventDefault();
		if (value.trim() === '' || assistant.busy) return;
		send(value);
		value = '';
		composer?.focus();
	}
</script>

<div class="flex h-full min-h-0 flex-col gap-3">
	<div
		bind:this={thread}
		onscroll={onScroll}
		role="log"
		aria-label="Conversation"
		aria-live="polite"
		aria-relevant="additions"
		class="min-h-0 flex-1 overflow-y-auto"
	>
		<div bind:this={content} class="flex flex-col gap-6 py-1">
			{#if assistant.turns.length === 0}
				<div class="flex flex-col gap-3">
					<p class="text-sm text-ink-muted">
						Ask about the catalogue. Each Question is answered on its own: the assistant does not
						remember the earlier ones.
					</p>
					<ul class="flex flex-wrap gap-2" aria-label="Example Questions">
						{#each examples as example (example)}
							<li>
								<button
									type="button"
									class="hit rounded-full bg-chip px-3 py-1 text-sm text-ink-muted hover:text-ink disabled:opacity-50"
									disabled={assistant.busy}
									onclick={() => send(example)}
								>
									{example}
								</button>
							</li>
						{/each}
					</ul>
				</div>
			{:else}
				{#if assistant.turns.length >= MAX_TURNS}
					<p class="text-xs text-ink-muted">Only the last {MAX_TURNS} Questions are kept.</p>
				{/if}
				<ol class="flex flex-col gap-6">
					{#each assistant.turns as turn (turn)}
						<ChatTurn {turn} {toolProvider} onFollowUp={send} />
					{/each}
				</ol>
			{/if}
		</div>
	</div>

	<form class="flex items-start gap-2" onsubmit={submit} aria-label="Ask a Question">
		<label for="explore-question" class="sr-only">Ask about the catalogue</label>
		<input
			id="explore-question"
			bind:this={composer}
			name="question"
			type="text"
			autocomplete="off"
			enterkeyhint="send"
			maxlength={MAX_QUESTION}
			placeholder="Which Dance type has the most Tunes?"
			bind:value
			class="min-w-0 flex-1 rounded-md border border-line bg-surface px-3 py-2 text-ink placeholder:text-ink-muted"
		/>
		<button type="submit" class="btn-accent" disabled={assistant.busy || value.trim() === ''}>
			Send
		</button>
	</form>
</div>
