<script lang="ts">
	import type { Artist } from '#lib/artists.js';
	import { session } from '#lib/session.svelte.js';

	interface Props {
		artist: Artist;
		/** A "+ Add…" link was activated: the page opens the same editor as "Edit details". */
		onedit: () => void;
	}

	let { artist, onedit }: Props = $props();

	const kind = $derived(
		artist.kind === 'band' ? 'Band' : artist.kind === 'musician' ? 'Musician' : null
	);
	const instruments = $derived((artist.instruments ?? []).join(', '));

	/** The details in order; each with its value, or the "+ Add…" label that stands for an empty one. */
	const rows = $derived([
		{ id: 'kind', label: 'Kind', value: kind, add: 'Add a kind' },
		{ id: 'instruments', label: 'Instruments', value: instruments, add: 'Add instruments' },
		{ id: 'origin', label: 'Origin', value: artist.origin, add: 'Add an origin' },
		{
			id: 'active',
			label: 'Active',
			value: artist.activeSince ? `since ${artist.activeSince}` : null,
			add: 'Add the year it started'
		},
		{ id: 'website', label: 'Website', value: artist.website, add: 'Add a website' },
		{ id: 'bio', label: 'Bio', value: artist.bio, add: 'Add a short bio' }
	]);
	const shown = $derived(rows.filter((row) => row.value || session.account));
</script>

{#if shown.length > 0}
	<section class="card p-5" aria-labelledby="artist-about-heading" data-testid="artist-about">
		<h2 id="artist-about-heading" class="text-xl font-semibold tracking-tight">About</h2>
		<dl class="mt-3 grid grid-cols-[auto_minmax(0,1fr)] gap-x-6 gap-y-3 text-sm">
			{#each shown as row (row.id)}
				<dt class="text-ink-muted">{row.label}</dt>
				<dd class="min-w-0 break-words" data-testid="about-{row.id}">
					{#if row.value && row.id === 'website'}
						<!-- eslint-disable svelte/no-navigation-without-resolve -- an external website -->
						<a
							href={row.value}
							rel="noopener noreferrer"
							target="_blank"
							class="text-accent-ink hover:underline"
						>
							{row.value}
						</a>
						<!-- eslint-enable svelte/no-navigation-without-resolve -->
					{:else if row.value}
						<span class={row.id === 'bio' ? 'whitespace-pre-line' : ''}>{row.value}</span>
						{#if row.id === 'bio' && artist.detailSources?.bio === 'generated'}
							<p class="mt-1 text-xs text-ink-muted" data-testid="bio-mark">
								Generated from the details
							</p>
						{/if}
					{:else}
						<button
							type="button"
							class="font-medium text-accent-ink hover:underline"
							onclick={onedit}
						>
							+ {row.add}
						</button>
					{/if}
				</dd>
			{/each}
		</dl>
	</section>
{/if}
