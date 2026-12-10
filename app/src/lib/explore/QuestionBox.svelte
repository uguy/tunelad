<script lang="ts">
	import { MAX_QUESTION } from '#lib/explore/openui/actions.js';

	let {
		busy,
		value = $bindable(''),
		examples,
		onAsk
	}: {
		busy: boolean;
		value?: string;
		examples: string[];
		onAsk: (text: string) => void;
	} = $props();

	function submit(event: SubmitEvent) {
		event.preventDefault();
		if (value.trim() !== '') onAsk(value);
	}
</script>

<form class="card flex flex-col gap-3 p-4" onsubmit={submit} aria-label="Ask a Question">
	<label for="explore-question" class="text-sm font-semibold">Ask about the catalogue</label>
	<div class="flex flex-wrap items-start gap-2">
		<input
			id="explore-question"
			name="question"
			type="text"
			autocomplete="off"
			maxlength={MAX_QUESTION}
			placeholder="Which Dance type has the most Tunes?"
			bind:value
			class="min-w-0 flex-1 rounded-md border border-line bg-surface px-3 py-2 text-ink placeholder:text-ink-muted"
		/>
		<button type="submit" class="btn-accent" disabled={busy || value.trim() === ''}>Ask</button>
	</div>
	<ul class="flex flex-wrap gap-2" aria-label="Example Questions">
		{#each examples as example (example)}
			<li>
				<button
					type="button"
					class="hit rounded-full bg-chip px-3 py-1 text-sm text-ink-muted hover:text-ink disabled:opacity-50"
					disabled={busy}
					onclick={() => onAsk(example)}
				>
					{example}
				</button>
			</li>
		{/each}
	</ul>
</form>
