<script lang="ts">
	import { onMount, tick } from 'svelte';
	import { abcPlayer, loadAbcjs, type Abcjs } from './abcPlayer.svelte.js';

	let { abc, title }: { abc: string | null | undefined; title: string } = $props();

	const uid = $props.id();
	const key = `viewer:${uid}`;

	let view = $state<'sheet' | 'abc'>('sheet');
	let sheet = $state<HTMLElement>();
	let abcjs = $state.raw<Abcjs | null>(null);
	let loadFailed = $state(false);
	let tempo = $state(100);

	const playing = $derived(abcPlayer.isPlaying(key));
	const starting = $derived(abcPlayer.isStarting(key));
	const error = $derived(abcPlayer.failure?.key === key ? abcPlayer.failure.message : '');

	// abcjs is large: it is fetched once a tune with a transcription is opened, and by no other page
	onMount(() => {
		loadAbcjs()
			.then((module) => (abcjs = module))
			.catch(() => (loadFailed = true));
		return () => abcPlayer.release(key);
	});

	// The sheet is drawn when the library is there and the sheet view is shown
	$effect(() => {
		if (!abcjs || !abc || view !== 'sheet' || !sheet) return;
		abcjs.renderAbc(sheet, abc, { responsive: 'resize', add_classes: true });
	});

	function play() {
		if (!abcjs || !abc || starting) return;
		void abcPlayer.play(key, [abc], { tempo });
	}

	async function show(next: 'sheet' | 'abc') {
		view = next;
		await tick();
	}

	const tabClass = (current: boolean) =>
		`rounded-full px-4 py-1.5 text-sm font-medium transition-colors ${
			current ? 'bg-accent-strong text-on-accent' : 'text-ink hover:bg-surface-muted'
		}`;
</script>

{#if !abc}
	<p class="card p-6 text-ink-muted">This tune has no transcription yet.</p>
{:else}
	<div class="card flex flex-col gap-4 p-4 sm:p-6">
		<div class="flex flex-wrap items-center justify-between gap-3">
			<div
				role="group"
				aria-label="Transcription view"
				class="inline-flex rounded-full ring-1 ring-line"
			>
				<button
					type="button"
					class={tabClass(view === 'sheet')}
					aria-pressed={view === 'sheet'}
					onclick={() => show('sheet')}
				>
					Sheet music
				</button>
				<button
					type="button"
					class={tabClass(view === 'abc')}
					aria-pressed={view === 'abc'}
					onclick={() => show('abc')}
				>
					ABC text
				</button>
			</div>

			<div class="flex flex-wrap items-center gap-3">
				<label class="flex items-center gap-2 text-sm text-ink-muted">
					Tempo
					<input
						type="range"
						min="50"
						max="150"
						step="10"
						bind:value={tempo}
						disabled={playing || starting}
						aria-valuetext="{tempo}%"
					/>
					<span class="w-10 tabular-nums" aria-hidden="true">{tempo}%</span>
				</label>
				{#if playing}
					<button type="button" class="btn-accent" onclick={() => abcPlayer.stop()}>Stop</button>
				{:else}
					<button type="button" class="btn-accent" onclick={play} disabled={!abcjs || starting}>
						{starting ? 'Loading sound…' : 'Play'}
					</button>
				{/if}
			</div>
		</div>

		{#if error}
			<p role="alert" class="rounded-md bg-danger-soft px-3 py-2 text-sm text-danger">{error}</p>
		{/if}
		<p class="sr-only" role="status">{playing ? `Playing ${title}` : ''}</p>

		{#if loadFailed}
			<p role="alert" class="rounded-md bg-danger-soft px-3 py-2 text-sm text-danger">
				The sheet music could not be loaded. The ABC text is still available.
			</p>
		{/if}

		{#if view === 'sheet' && !loadFailed}
			<div
				bind:this={sheet}
				class="overflow-x-auto text-ink"
				role="img"
				aria-label="Sheet music of {title}. The ABC text view gives the notes as text."
			>
				{#if !abcjs}<p class="text-ink-muted">Loading the sheet music…</p>{/if}
			</div>
		{:else}
			<!-- A scrollable region must be reachable by keyboard -->
			<!-- svelte-ignore a11y_no_noninteractive_tabindex -->
			<pre
				class="overflow-x-auto rounded-md bg-canvas p-4 text-sm"
				aria-label="ABC notation of {title}"
				tabindex="0">{abc}</pre>
		{/if}
	</div>
{/if}
