<script lang="ts">
	import { viewMode, type ViewChoice } from '../viewMode.svelte.js';

	const choices: { id: ViewChoice; label: string }[] = [
		{ id: 'compact', label: 'Compact' },
		{ id: 'list', label: 'List' }
	];
</script>

<!-- Under 640px Compact behaves as List, so the choice would do nothing: it is not offered -->
<div
	role="group"
	aria-label="View"
	class="hidden divide-x divide-line overflow-hidden rounded-full border border-line bg-surface text-sm font-medium sm:inline-flex"
>
	{#each choices as choice (choice.id)}
		<button
			type="button"
			aria-pressed={viewMode.choice === choice.id}
			class="hit px-4 transition-colors {viewMode.choice === choice.id
				? 'bg-accent-soft text-accent-ink'
				: 'text-ink hover:bg-canvas'}"
			onclick={() => viewMode.set(choice.id)}
		>
			{choice.label}
		</button>
	{/each}
</div>
