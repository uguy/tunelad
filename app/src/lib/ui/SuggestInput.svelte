<script lang="ts">
	import type { HTMLInputAttributes } from 'svelte/elements';

	let {
		value = $bindable(''),
		suggest,
		...rest
	}: {
		value?: string;
		/** The names to suggest for what has been typed; failures are swallowed (the field still takes any text). */
		suggest: (typed: string) => Promise<string[]>;
	} & Omit<HTMLInputAttributes, 'value' | 'list'> = $props();

	const uid = $props.id();
	let options = $state.raw<string[]>([]);
	/** The latest asked, so that a slow answer to an earlier text is dropped. */
	let asked = 0;

	// The browser filters the list as it shows it; the asks wait until the typing pauses
	$effect(() => {
		const typed = value;
		const mine = ++asked;
		const timer = setTimeout(async () => {
			try {
				const names = await suggest(typed);
				if (mine === asked) options = names;
			} catch {
				if (mine === asked) options = [];
			}
		}, 200);
		return () => clearTimeout(timer);
	});
</script>

<input type="text" autocomplete="off" list="{uid}-options" bind:value {...rest} />
<datalist id="{uid}-options">
	{#each options as option (option)}
		<option value={option}></option>
	{/each}
</datalist>
