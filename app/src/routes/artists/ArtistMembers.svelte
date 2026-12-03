<script lang="ts">
	import { resolve } from '$app/paths';
	import { formatYears, initials, type Artist } from '#lib/artists.js';
	import { session } from '#lib/session.svelte.js';

	interface Props {
		artist: Artist;
		/** The "+ Add…" link was activated: the page opens the same editor as "Edit details". */
		onedit: () => void;
	}

	let { artist, onedit }: Props = $props();

	/** A Band lists its members, a Musician the bands it belongs to; an unclassified Artist lists what it has. */
	const isBand = $derived(artist.kind === 'band' || (!artist.kind && artist.members.length > 0));
	const people = $derived(isBand ? artist.members : artist.bands);
	const heading = $derived(isBand ? 'Members' : 'Member of');
	const add = $derived(isBand ? 'Add a member' : 'Add a band');
	const offered = $derived(!!session.account);
</script>

{#if people.length > 0 || (offered && artist.kind)}
	<section class="card p-5" aria-labelledby="artist-members-heading" data-testid="artist-members">
		<h2 id="artist-members-heading" class="text-xl font-semibold tracking-tight">{heading}</h2>
		<ul class="mt-3 flex flex-col gap-2">
			{#each people as person (person.id)}
				{@const years = formatYears(person.from, person.until)}
				<li class="flex items-center gap-3">
					<span
						aria-hidden="true"
						class="grid h-8 w-8 shrink-0 place-items-center rounded-full bg-chip text-xs font-bold text-ink-muted"
					>
						{initials(person.name)}
					</span>
					<a
						href={resolve(`/artists/${encodeURIComponent(person.id)}` as '/')}
						class="min-w-0 truncate font-medium hover:underline"
					>
						{person.name}
					</a>
					{#if years}<span class="text-sm text-ink-muted tabular-nums">{years}</span>{/if}
				</li>
			{/each}
		</ul>
		{#if offered}
			<button
				type="button"
				class="mt-3 text-sm font-medium text-accent-ink hover:underline"
				onclick={onedit}
			>
				+ {add}
			</button>
		{/if}
	</section>
{/if}
