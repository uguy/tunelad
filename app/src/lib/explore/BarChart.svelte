<script lang="ts">
	import type { Table } from '../explore.svelte.js';
	import ChartTable from './ChartTable.svelte';
	import { series } from './props.js';

	let {
		title,
		data,
		labelColumn,
		valueColumn
	}: { title: string; data: Table; labelColumn: string; valueColumn: string } = $props();

	const points = $derived(series(data, labelColumn, valueColumn) ?? []);
	const max = $derived(Math.max(1, ...points.map((p) => p.value)));

	const WIDTH = 600;
	const LABELS = 170;
	const ROW = 28;
	const BAR = 18;
	const VALUES = 60;
	const height = $derived(points.length * ROW);

	const clip = (label: string) => (label.length > 24 ? `${label.slice(0, 23)}…` : label);
	const summary = $derived(
		`${title}: ${points
			.slice(0, 5)
			.map((p) => `${p.label} ${p.value}`)
			.join(', ')}${points.length > 5 ? ` and ${points.length - 5} more` : ''}`
	);
</script>

<figure class="card flex flex-col gap-2 p-4">
	<figcaption class="font-semibold">{title}</figcaption>
	{#if points.length === 0}
		<p class="text-sm text-ink-muted">Nothing yet.</p>
	{:else}
		<svg viewBox="0 0 {WIDTH} {height}" role="img" aria-label={summary} class="h-auto w-full">
			{#each points as point, i (i)}
				{@const width = (point.value / max) * (WIDTH - LABELS - VALUES)}
				<g transform="translate(0 {i * ROW})">
					<text x={LABELS - 8} y={BAR / 2 + 5} text-anchor="end" class="fill-ink text-[13px]">
						{clip(point.label)}
					</text>
					<rect
						x={LABELS}
						y="0"
						width={Math.max(width, 1)}
						height={BAR}
						rx="3"
						class="fill-accent"
					/>
					<text
						x={LABELS + Math.max(width, 1) + 6}
						y={BAR / 2 + 5}
						class="fill-ink-muted text-[13px]"
					>
						{point.value}
					</text>
				</g>
			{/each}
		</svg>
		<ChartTable {title} labelHeader={labelColumn} valueHeader={valueColumn} {points} />
	{/if}
</figure>
