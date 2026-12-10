<script lang="ts">
	import { cellText } from './props.js';

	let { label, value, hint }: { label: string; value: unknown; hint?: string } = $props();
</script>

<div class="card flex flex-col gap-1 p-4">
	<p class="text-sm font-medium text-ink-muted">{label}</p>
	<p class="text-3xl font-bold tracking-tight text-ink tabular-nums">{cellText(value)}</p>
	{#if hint}<p class="text-xs text-ink-muted">{hint}</p>{/if}
</div>
