<script lang="ts">
	import { seekTarget } from './seekKeys.js';

	interface Props {
		/** The waveform's peaks, from 0 to 1; null or empty draws a flat placeholder. */
		peaks: number[] | null;
		/** How much of the track has played, from 0 to 1: that part is drawn in the accent colour. */
		progress?: number;
		/** What the waveform is of, for its accessible name. */
		label: string;
		/** The accessible name when it is not "seek <label>". */
		name?: string;
		/** What a screen reader says of the position, when it is not the percentage. */
		valuetext?: string;
		/** The player bar's variant: 28 px tall, bars without a reflection, a thin line while there are no peaks. */
		compact?: boolean;
		/** The track's length in seconds, when known: the keys then move by seconds and the markers can be placed. */
		duration?: number;
		/** Where each Performance starts (seconds); a faint tick marks each one once the duration is known. */
		starts?: number[];
		/** The user picked a point of the track, as a share of its duration from 0 to 1. */
		onseek?: (fraction: number) => void;
	}

	let {
		peaks,
		progress = 0,
		label,
		name,
		valuetext,
		compact = false,
		duration = 0,
		starts = [],
		onseek
	}: Props = $props();

	const uid = $props.id();
	const WIDTH = 200;
	/** The baseline of the large variant: bars rise above it, and their reflection hangs below. */
	const BASE = 44;
	const HEIGHT = 60;
	/** The compact variant: bars grow both ways from the middle of 28 units. */
	const MIDDLE = 14;

	const ready = $derived(peaks !== null && peaks.length > 0);
	const bars = $derived(
		(peaks ?? []).map((peak, i, all) => {
			const step = WIDTH / all.length;
			const p = Math.max(0, Math.min(1, peak));
			return compact
				? { x: i * step, width: step * 0.7, up: Math.max(1, p * (MIDDLE - 1)), down: 0 }
				: { x: i * step, width: step * 0.7, up: Math.max(1, p * (BASE - 2)), down: p * 14 };
		})
	);
	const clamped = $derived(Math.max(0, Math.min(1, progress)));
	const known = $derived(duration > 0);
	const ticks = $derived(
		known ? starts.map((s) => Math.max(0, Math.min(1, s / duration)) * 100) : []
	);

	const clampFraction = (fraction: number) => Math.max(0, Math.min(1, fraction));

	function fractionAt(event: PointerEvent) {
		const box = (event.currentTarget as HTMLElement).getBoundingClientRect();
		return box.width > 0 ? clampFraction((event.clientX - box.left) / box.width) : null;
	}

	let dragging = false;

	function press(event: PointerEvent) {
		if (event.button !== 0) return;
		const fraction = fractionAt(event);
		if (fraction === null) return;
		dragging = true;
		(event.currentTarget as HTMLElement).setPointerCapture?.(event.pointerId);
		onseek?.(fraction);
	}

	function drag(event: PointerEvent) {
		if (!dragging) return;
		const fraction = fractionAt(event);
		if (fraction !== null) onseek?.(fraction);
	}

	function release() {
		dragging = false;
	}

	function seekByKey(event: KeyboardEvent) {
		if (event.altKey || event.ctrlKey || event.metaKey) return;
		if (known) {
			const target = seekTarget(event.key, clamped * duration, duration, starts);
			if (target === null) return;
			event.preventDefault();
			onseek?.(clampFraction(target / duration));
			return;
		}
		const moves: Record<string, number> = {
			ArrowRight: clamped + 0.05,
			ArrowUp: clamped + 0.05,
			ArrowLeft: clamped - 0.05,
			ArrowDown: clamped - 0.05,
			Home: 0,
			End: 1
		};
		if (event.key in moves) {
			event.preventDefault();
			onseek?.(clampFraction(moves[event.key]));
		}
	}
</script>

{#snippet shape()}
	{#if ready && compact}
		{#each bars as bar, i (i)}
			<rect x={bar.x} y={MIDDLE - bar.up} width={bar.width} height={bar.up * 2} />
		{/each}
	{:else if ready}
		{#each bars as bar, i (i)}
			<rect x={bar.x} y={BASE - bar.up} width={bar.width} height={bar.up} />
			<rect
				x={bar.x}
				y={BASE + 1}
				width={bar.width}
				height={bar.down}
				class="reflection"
				opacity="0.5"
			/>
		{/each}
	{:else if compact}
		<!-- No peaks yet: a thin progress line -->
		<rect x="0" y={MIDDLE - 1.5} width={WIDTH} height="3" />
	{:else}
		<rect x="0" y={BASE - 1} width={WIDTH} height="2" />
	{/if}
{/snippet}

<div
	role="slider"
	tabindex="0"
	aria-label={name ?? `seek ${label}`}
	aria-valuemin={0}
	aria-valuemax={known ? Math.round(duration) : 100}
	aria-valuenow={known ? Math.round(clamped * duration) : Math.round(clamped * 100)}
	aria-valuetext={valuetext ?? `${Math.round(clamped * 100)}%`}
	data-testid={ready ? 'waveform' : 'waveform-placeholder'}
	class="relative w-full cursor-pointer touch-none rounded-sm select-none focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent {compact
		? 'flex h-11 items-center'
		: 'h-14'}"
	onpointerdown={press}
	onpointermove={drag}
	onpointerup={release}
	onpointercancel={release}
	onkeydown={seekByKey}
>
	<svg
		viewBox="0 0 {WIDTH} {compact ? 2 * MIDDLE : HEIGHT}"
		preserveAspectRatio="none"
		class="w-full {compact ? 'h-7' : 'h-full'}"
		aria-hidden="true"
		data-testid="waveform-drawing"
	>
		<defs>
			<clipPath id="{uid}-played">
				<rect
					x="0"
					y="0"
					width={clamped * WIDTH}
					height={compact ? 2 * MIDDLE : HEIGHT}
					data-testid="played-clip"
				/>
			</clipPath>
		</defs>
		<g class="fill-wave">{@render shape()}</g>
		<g class="fill-accent" clip-path="url(#{uid}-played)">{@render shape()}</g>
	</svg>
	{#each ticks as tick, i (i)}
		<span
			aria-hidden="true"
			data-testid="tick"
			class="pointer-events-none absolute inset-y-1 w-px bg-ink opacity-40"
			style:left="{tick}%"
		></span>
	{/each}
</div>
