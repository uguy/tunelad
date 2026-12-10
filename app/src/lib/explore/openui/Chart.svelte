<script module lang="ts">
	import { z } from 'zod/v4';

	export const schema = z.object({
		kind: z.enum(['bar', 'line']),
		labels: z.array(z.string()),
		series: z.array(z.object({ name: z.string(), values: z.array(z.number()) }))
	});
</script>

<script lang="ts">
	import type { ComponentRenderProps } from '@openuidev/svelte-lang';
	import { figure, plot } from './helpers.js';

	let { props }: ComponentRenderProps<typeof schema> = $props();

	// Literal class names, so that Tailwind finds them; a series is told apart by its legend, not by colour alone
	const fills = ['fill-accent', 'fill-ink-muted', 'fill-accent-deep', 'fill-success'];
	const strokes = ['stroke-accent', 'stroke-ink-muted', 'stroke-accent-deep', 'stroke-success'];
	const swatches = ['bg-accent', 'bg-ink-muted', 'bg-accent-deep', 'bg-success'];

	const data = $derived(plot(props.labels, props.series));
	const many = $derived(data.series.length > 1);
	const max = $derived(Math.max(1, ...data.series.flatMap((s) => s.values.map((v) => v ?? 0))));
	const min = $derived(Math.min(0, ...data.series.flatMap((s) => s.values.map((v) => v ?? 0))));

	const summary = $derived(
		`${props.kind === 'line' ? 'Line' : 'Bar'} chart: ${data.series
			.map((s) => {
				const shown = data.labels
					.map((l, i) => [l, s.values[i]] as const)
					.filter(([, v]) => v !== undefined);
				return `${s.name}: ${shown
					.slice(0, 5)
					.map(([l, v]) => `${l} ${figure(v)}`)
					.join(', ')}${shown.length > 5 ? ` and ${shown.length - 5} more` : ''}`;
			})
			.join('; ')}`
	);

	const clip = (label: string) => (label.length > 24 ? `${label.slice(0, 23)}…` : label);

	// bars: one row per label, one bar per series
	const WIDTH = 600;
	const LABELS = 170;
	const VALUES = 60;
	const BAR = 16;
	const GAP = 10;
	const group = $derived(data.series.length * BAR);
	const barsHeight = $derived(data.labels.length * (group + GAP));
	const span = $derived(max - Math.min(0, min));
	const barWidth = (v: number) => (Math.max(v, 0) / span) * (WIDTH - LABELS - VALUES);

	// lines: one point per label
	const HEIGHT = 220;
	const LEFT = 56;
	const RIGHT = 12;
	const TOP = 12;
	const BOTTOM = 36;
	const x = (i: number) =>
		data.labels.length < 2
			? (LEFT + WIDTH - RIGHT) / 2
			: LEFT + (i / (data.labels.length - 1)) * (WIDTH - LEFT - RIGHT);
	const y = (v: number) => TOP + (1 - (v - min) / (max - min)) * (HEIGHT - TOP - BOTTOM);
	// a series is drawn in runs: a missing value breaks the line instead of joining its neighbours
	const runs = (values: (number | undefined)[]) => {
		const out: string[] = [];
		let run: string[] = [];
		values.forEach((v, i) => {
			if (v === undefined) {
				if (run.length) out.push(run.join(' '));
				run = [];
			} else run.push(`${x(i)},${y(v)}`);
		});
		if (run.length) out.push(run.join(' '));
		return out;
	};
</script>

<figure class="flex flex-col gap-2">
	{#if data.labels.length === 0}
		<p class="text-sm text-ink-muted">Nothing yet.</p>
	{:else}
		{#if props.kind === 'line'}
			<svg viewBox="0 0 {WIDTH} {HEIGHT}" role="img" aria-label={summary} class="h-auto w-full">
				<line x1={LEFT} x2={WIDTH - RIGHT} y1={y(min)} y2={y(min)} class="stroke-line" />
				<text x={LEFT - 6} y={y(max) + 4} text-anchor="end" class="fill-ink-muted text-[12px]">
					{figure(max)}
				</text>
				<text x={LEFT - 6} y={y(min) + 4} text-anchor="end" class="fill-ink-muted text-[12px]">
					{figure(min)}
				</text>
				{#each data.series as s, j (j)}
					{#each runs(s.values) as points, k (k)}
						<polyline {points} fill="none" stroke-width="2" class={strokes[j % strokes.length]} />
					{/each}
					{#each s.values as v, i (i)}
						{#if v !== undefined}
							<circle cx={x(i)} cy={y(v)} r="3" class={fills[j % fills.length]} />
						{/if}
					{/each}
				{/each}
				<text x={x(0)} y={HEIGHT - 8} text-anchor="start" class="fill-ink-muted text-[12px]">
					{clip(data.labels[0])}
				</text>
				{#if data.labels.length > 1}
					<text
						x={x(data.labels.length - 1)}
						y={HEIGHT - 8}
						text-anchor="end"
						class="fill-ink-muted text-[12px]"
					>
						{clip(data.labels[data.labels.length - 1])}
					</text>
				{/if}
			</svg>
		{:else}
			<svg viewBox="0 0 {WIDTH} {barsHeight}" role="img" aria-label={summary} class="h-auto w-full">
				{#each data.labels as label, i (i)}
					<g transform="translate(0 {i * (group + GAP)})">
						<text x={LABELS - 8} y={group / 2 + 5} text-anchor="end" class="fill-ink text-[13px]">
							{clip(label)}
						</text>
						{#each data.series as s, j (j)}
							{@const v = s.values[i]}
							{#if v !== undefined}
								<rect
									x={LABELS}
									y={j * BAR}
									width={Math.max(barWidth(v), 1)}
									height={BAR - 2}
									rx="3"
									class={fills[j % fills.length]}
								/>
								<text
									x={LABELS + Math.max(barWidth(v), 1) + 6}
									y={j * BAR + BAR / 2 + 4}
									class="fill-ink-muted text-[12px]"
								>
									{figure(v)}
								</text>
							{/if}
						{/each}
					</g>
				{/each}
			</svg>
		{/if}
		{#if many}
			<ul class="flex flex-wrap gap-x-4 gap-y-1 text-xs text-ink-muted">
				{#each data.series as s, j (j)}
					<li class="flex items-center gap-1.5">
						<span class="size-2.5 rounded-sm {swatches[j % swatches.length]}" aria-hidden="true"
						></span>
						{s.name}
					</li>
				{/each}
			</ul>
		{/if}
		<!-- The same figures as the picture, for assistive technology -->
		<table class="sr-only">
			<caption>{summary}</caption>
			<thead>
				<tr>
					<th scope="col">Label</th>
					{#each data.series as s, j (j)}<th scope="col">{s.name}</th>{/each}
				</tr>
			</thead>
			<tbody>
				{#each data.labels as label, i (i)}
					<tr>
						<th scope="row">{label}</th>
						{#each data.series as s, j (j)}<td>{figure(s.values[i])}</td>{/each}
					</tr>
				{/each}
			</tbody>
		</table>
	{/if}
</figure>
