<script lang="ts">
	import { EnrichmentError } from '#lib/enrichment.js';

	interface Props {
		/** Asks the sources and answers with what to tell the reader; a refusal is told by the component. */
		search: () => Promise<string>;
		/** Why a search is not possible (the Album lacks an artist, say); the button is disabled and says so. */
		unavailable?: string;
		class?: string;
	}

	let { search, unavailable = '', class: classes = '' }: Props = $props();

	const uid = $props.id();
	let busy = $state(false);
	let message = $state('');
	let failed = $state(false);

	async function run() {
		busy = true;
		failed = false;
		message = '';
		try {
			message = await search();
		} catch (e) {
			failed = true;
			message =
				e instanceof EnrichmentError
					? e.message
					: 'The search could not be made. Try again in a moment.';
		} finally {
			busy = false;
		}
	}
</script>

<button
	type="button"
	class="btn-quiet {classes}"
	aria-busy={busy}
	aria-describedby={unavailable ? `${uid}-reason` : undefined}
	disabled={busy || !!unavailable}
	onclick={run}
>
	{busy ? 'Searching the net…' : 'Search the net'}
</button>
{#if unavailable}
	<p id="{uid}-reason" class="basis-full text-xs text-ink-muted">{unavailable}</p>
{/if}
<p
	class="basis-full text-sm {failed ? 'text-danger' : 'text-ink-muted'} empty:hidden"
	role="status"
	aria-live="polite"
	data-testid="search-the-net-message"
>
	{message}
</p>
