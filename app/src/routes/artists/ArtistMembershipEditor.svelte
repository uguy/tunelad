<script lang="ts" module>
	/** A row of the editor; the years are numbers while they are set. */
	export interface MembershipRow {
		key: number;
		name: string;
		from: number | null;
		until: number | null;
	}
</script>

<script lang="ts">
	import { tick } from 'svelte';
	import SuggestInput from '#lib/ui/SuggestInput.svelte';

	interface Props {
		/** The members of a Band, or the bands of a Musician. */
		rows: MembershipRow[];
		/** "Members" or "Member of bands". */
		legend: string;
		/** What one row is called: "member" or "band". */
		noun: string;
		/** The names to suggest for what has been typed. */
		suggest: (typed: string) => Promise<string[]>;
		/** The refusal of the server, shown with the group. */
		error?: string;
		/** The id the error message gets. */
		errorId: string;
		/** Said to assistive technology when a row is added or removed. */
		announce: (text: string) => void;
	}

	let {
		rows = $bindable(),
		legend,
		noun,
		suggest,
		error = '',
		errorId,
		announce
	}: Props = $props();

	const uid = $props.id();
	let next = 1000;
	let list: HTMLElement | undefined = $state();

	const inputClass =
		'block w-full rounded-md border-line text-sm focus:border-accent focus:ring-accent';

	async function add() {
		rows = [...rows, { key: next++, name: '', from: null, until: null }];
		announce(`Added a ${noun}, ${rows.length} in all`);
		await tick();
		list?.querySelector<HTMLInputElement>(`[data-row="${rows.length - 1}"] input`)?.focus();
	}

	async function remove(index: number) {
		const gone = rows[index].name.trim() || `the empty ${noun}`;
		rows = rows.filter((_, i) => i !== index);
		announce(`Removed ${gone}, ${rows.length} left`);
		await tick();
		// the focus goes on to the row that took the place, or to "Add" when none is left
		const target =
			list?.querySelector<HTMLElement>(`[data-row="${Math.min(index, rows.length - 1)}"] input`) ??
			list?.querySelector<HTMLElement>('[data-add]');
		target?.focus();
	}
</script>

<fieldset
	class="min-w-0"
	aria-describedby={error ? errorId : undefined}
	data-testid="membership-editor"
	bind:this={list}
>
	<legend class="text-sm font-medium">{legend}</legend>
	<ul class="mt-1 flex flex-col gap-2">
		{#each rows as row, index (row.key)}
			<li class="flex flex-wrap items-end gap-2" data-row={index}>
				<label class="min-w-40 flex-1 text-xs text-ink-muted">
					<span class="sr-only">Name of {noun} {index + 1}</span>
					<SuggestInput
						class={inputClass}
						placeholder="Name"
						maxlength={200}
						{suggest}
						bind:value={row.name}
						aria-invalid={error ? 'true' : undefined}
					/>
				</label>
				<label class="w-24 text-xs text-ink-muted">
					From
					<input
						type="number"
						class="mt-0.5 {inputClass}"
						min="1000"
						inputmode="numeric"
						placeholder="Year"
						bind:value={row.from}
						aria-label="From year of {row.name.trim() || `${noun} ${index + 1}`}"
					/>
				</label>
				<label class="w-24 text-xs text-ink-muted">
					Until
					<input
						type="number"
						class="mt-0.5 {inputClass}"
						min="1000"
						inputmode="numeric"
						placeholder="Year"
						bind:value={row.until}
						aria-label="Until year of {row.name.trim() || `${noun} ${index + 1}`}"
					/>
				</label>
				<button
					type="button"
					class="btn-quiet"
					aria-label="Remove {row.name.trim() || `${noun} ${index + 1}`}"
					onclick={() => void remove(index)}
				>
					Remove
				</button>
			</li>
		{/each}
	</ul>
	<button
		type="button"
		class="mt-2 text-sm font-medium text-accent-ink hover:underline"
		data-add
		id="{uid}-add"
		onclick={() => void add()}
	>
		+ Add a {noun}
	</button>
	{#if error}
		<p id={errorId} class="mt-1 text-sm text-danger">{error}</p>
	{/if}
</fieldset>
