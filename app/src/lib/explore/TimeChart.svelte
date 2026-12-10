<script lang="ts">
	import type { Table } from '../explore.svelte.js';
	import ChartTable from './ChartTable.svelte';
	import { series } from './props.js';

	let {
		title,
		data,
		xColumn,
		yColumn
	}: { title: string; data: Table; xColumn: string; yColumn: string } = $props();

	const points = $derived(series(data, xColumn, yColumn) ?? []);
	const max = $derived(Math.max(1, ...points.map((p) => p.value)));

	const WIDTH = 600;
	const HEIGHT = 220;
	const LEFT = 40;
	const RIGHT = 12;
	const TOP = 12;
	const BOTTOM = 28;

	const x = (i: number) =>
		points.length === 1
			? (LEFT + WIDTH - RIGHT) / 2
			: LEFT + (i / (points.length - 1)) * (WIDTH - LEFT - RIGHT);
	const y = (value: number) => TOP + (1 - value / max) * (HEIGHT - TOP - BOTTOM);
	const line = $derived(points.map((p, i) => `${x(i)},${y(p.value)}`).join(' '));
	const area = $derived(`${x(0)},${y(0)} ${line} ${x(points.length - 1)},${y(0)}`);
	const summary = $derived(
		points.length === 0
			? title
			: `${title}: from ${points[0].label} to ${points[points.length - 1].label}, highest ${max}`
	);
</script>

<figure class="card flex flex-col gap-2 p-4">
	<figcaption class="font-semibold">{title}</figcaption>
	{#if points.length === 0}
		<p class="text-sm text-ink-muted">Nothing yet.</p>
	{:else}
		<svg viewBox="0 0 {WIDTH} {HEIGHT}" role="img" aria-label={summary} class="h-auto w-full">
			<line x1={LEFT} x2={WIDTH - RIGHT} y1={y(0)} y2={y(0)} class="stroke-line" />
			<text x={LEFT - 6} y={y(max) + 4} text-anchor="end" class="fill-ink-muted text-[12px]">
				{max}
			</text>
			<text x={LEFT - 6} y={y(0) + 4} text-anchor="end" class="fill-ink-muted text-[12px]">0</text>
			<polygon points={area} class="fill-accent-soft" />
			<polyline points={line} fill="none" stroke-width="2" class="stroke-accent" />
			{#each points as point, i (i)}
				<circle cx={x(i)} cy={y(point.value)} r="3" class="fill-accent" />
			{/each}
			<text x={x(0)} y={HEIGHT - 8} text-anchor="start" class="fill-ink-muted text-[12px]">
				{points[0].label}
			</text>
			{#if points.length > 1}
				<text
					x={x(points.length - 1)}
					y={HEIGHT - 8}
					text-anchor="end"
					class="fill-ink-muted text-[12px]"
				>
					{points[points.length - 1].label}
				</text>
			{/if}
		</svg>
		<ChartTable {title} labelHeader={xColumn} valueHeader={yColumn} {points} />
	{/if}
</figure>
