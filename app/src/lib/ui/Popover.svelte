<script lang="ts">
	import type { Snippet } from 'svelte';

	let {
		label,
		open = $bindable(false),
		children,
		onopen,
		triggerClass = 'btn-quiet',
		align = 'left'
	}: {
		/** What the trigger says, and the name of the panel. */
		label: string;
		open?: boolean;
		/** The panel's content; `close` closes it and returns the focus to the trigger. */
		children: Snippet<[() => void]>;
		/** Called each time the panel opens, to load what it lists. */
		onopen?: () => void;
		triggerClass?: string;
		align?: 'left' | 'right';
	} = $props();

	let root: HTMLElement | undefined = $state();
	let button: HTMLButtonElement | undefined = $state();

	function show() {
		open = true;
		onopen?.();
	}

	function close(restoreFocus = true) {
		open = false;
		if (restoreFocus) button?.focus();
	}

	function onkeydown(event: KeyboardEvent) {
		if (event.key !== 'Escape') return;
		// Handled here: the selection bar must not take this Escape as well
		event.preventDefault();
		close();
	}

	function onWindowPointerdown(event: PointerEvent) {
		if (open && root && !root.contains(event.target as Node)) close(false);
	}

	// The panel's first field takes the focus, as the keyboard user expects
	function focusFirst(panel: HTMLElement) {
		panel.querySelector<HTMLElement>('input, button')?.focus();
	}
</script>

<svelte:window onpointerdown={onWindowPointerdown} />

<div class="relative" bind:this={root}>
	<button
		bind:this={button}
		type="button"
		class={triggerClass}
		aria-haspopup="dialog"
		aria-expanded={open}
		onclick={() => (open ? close() : show())}
	>
		{label}
	</button>
	{#if open}
		<!-- A non-modal dialog: the page behind stays usable, Escape and a click outside close it -->
		<div
			role="dialog"
			aria-label={label}
			tabindex="-1"
			class="absolute top-full z-50 mt-2 w-[min(22rem,calc(100vw-2rem))] rounded-md bg-surface p-4 text-ink shadow-lg ring-1 ring-line {align ===
			'left'
				? 'left-0'
				: 'right-0'}"
			{onkeydown}
			{@attach focusFirst}
		>
			{@render children(close)}
		</div>
	{/if}
</div>
