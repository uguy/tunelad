<script lang="ts">
	import type { Option } from './props.js';

	let { options, onselect }: { options: Option[]; onselect?: (text: string) => void } = $props();
</script>

<ul class="flex flex-wrap gap-2" aria-label="Suggestions">
	{#each options as option, i (i)}
		<li>
			<button
				type="button"
				disabled={!onselect}
				onclick={() => onselect?.(option.text)}
				class="hit rounded-full bg-chip px-3 py-1 text-sm text-ink-muted enabled:hover:text-ink disabled:cursor-default"
			>
				{option.label}
			</button>
		</li>
	{/each}
</ul>
