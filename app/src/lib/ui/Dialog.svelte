<script lang="ts">
	import type { Snippet } from 'svelte';
	import Icon from '../Icon.svelte';

	let {
		open = $bindable(false),
		title,
		children,
		placement = 'center',
		wide = false,
		onclose
	}: {
		open?: boolean;
		/** The heading, which also names the dialog. */
		title: string;
		children: Snippet;
		/** Centred, or a panel along the end edge (a drawer). */
		placement?: 'center' | 'end';
		/** A wider centred dialog, for forms with a list in them. */
		wide?: boolean;
		/** Called once it has closed, whatever closed it (Escape, the backdrop, the close button, `open`). */
		onclose?: () => void;
	} = $props();

	const uid = $props.id();
	let dialog: HTMLDialogElement | undefined = $state();
	/** What had the focus when it opened, which gets it back when it closes. */
	let opener: HTMLElement | null = null;

	// The native dialog does the modal work: the page behind is inert, Tab stays inside, Escape closes it
	$effect(() => {
		if (!dialog) return;
		if (open && !dialog.open) {
			opener = document.activeElement instanceof HTMLElement ? document.activeElement : null;
			dialog.showModal();
		} else if (!open && dialog.open) {
			dialog.close();
		}
	});

	function closed() {
		open = false;
		const back = opener;
		opener = null;
		if (back?.isConnected) back.focus();
		onclose?.();
	}

	/** A click on the backdrop lands on the dialog itself, which has no padding: its content fills it. */
	function backdropClick(event: MouseEvent) {
		if (event.target === dialog) dialog?.close();
	}
</script>

<!-- Keyboard users have Escape and the close button; the click only adds the pointer's way out -->
<dialog
	bind:this={dialog}
	aria-labelledby="{uid}-title"
	class="m-auto max-h-[90dvh] {wide
		? 'w-[min(94vw,46rem)]'
		: 'w-[min(92vw,36rem)]'} overflow-hidden rounded-md bg-surface p-0 text-ink shadow-xl ring-1 ring-line backdrop:bg-ink/50 {placement ===
	'end'
		? 'mr-0 ml-auto h-dvh max-h-none w-[min(100vw,28rem)] rounded-r-none'
		: ''}"
	onclose={closed}
	onclick={backdropClick}
>
	{#if open}
		<div class="flex max-h-[inherit] min-h-0 flex-col {placement === 'end' ? 'h-dvh' : ''}">
			<header class="flex items-center justify-between gap-3 border-b border-line px-5 py-3">
				<h2 id="{uid}-title" class="text-lg font-semibold">{title}</h2>
				<button
					type="button"
					class="hit h-11 w-11 rounded-full text-ink-muted hover:bg-canvas hover:text-ink"
					aria-label="Close {title}"
					onclick={() => dialog?.close()}
				>
					<Icon name="close" />
				</button>
			</header>
			<div class="min-h-0 flex-1 overflow-y-auto px-5 py-4">
				{@render children()}
			</div>
		</div>
	{/if}
</dialog>
