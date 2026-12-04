<script lang="ts">
	import { resolve } from '$app/paths';
	import { onMount } from 'svelte';
	import { live } from '#lib/live.svelte.js';
	import { refreshOnLive } from '#lib/liveRefresh.js';
	import { formatOffset, hasOffset } from '#lib/offset.js';
	import { PagedList } from '#lib/paging.svelte.js';
	import InfiniteScroll from '#lib/ui/InfiniteScroll.svelte';
	import TuneService from '../Tunes.js';

	let { id }: { id: string } = $props();

	const service = new TuneService();
	// Rebuilt with the tune: the page is reused when the visitor goes from one tune to another
	const list = $derived(new PagedList((after) => service.tracks(id, after)));

	/** The Track has no page of its own: the Tracks page plays it; a Catalogue Track is read on its Album. */
	function trackHref(track: { id: string; catalogue: boolean; albumId?: string | null }) {
		if (!track.catalogue) return resolve(`/tracks?play=${encodeURIComponent(track.id)}`);
		return track.albumId ? resolve('/albums/[id]', { id: track.albumId }) : null;
	}

	$effect(() => {
		void list.reset();
	});

	// Performances come from any Track, so any Track's change may concern this Tune; also what was missed offline
	onMount(() =>
		refreshOnLive(
			live,
			['performance.changed', 'track.indexed', 'track.unindexed', 'tune.changed', 'album.changed'],
			() => void list.reload()
		)
	);
</script>

{#if list.items.length > 0}
	<section aria-labelledby="heard-in-heading" class="flex flex-col gap-2">
		<h2 id="heard-in-heading" class="text-lg font-semibold">Heard in</h2>
		<ul class="card divide-y divide-line">
			{#each list.items as track (track.id)}
				{@const href = trackHref(track)}
				<li class="flex flex-col gap-1 px-4 py-3" data-testid="heard-in-track">
					<div class="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-1">
						<p class="font-medium">
							{#if href}<a class="underline hover:text-ink" {href}>
									{track.title}
								</a>{:else}{track.title}{/if}
						</p>
						{#if track.catalogue}
							<p class="text-sm text-ink-muted">No audio yet</p>
						{:else}
							<a
								class="text-sm font-medium text-accent-ink underline"
								href={resolve(
									`/tracks?play=${encodeURIComponent(track.id)}${hasOffset(track.startOffsetSeconds) ? `&t=${track.startOffsetSeconds}` : ''}`
								)}
							>
								{hasOffset(track.startOffsetSeconds)
									? `Play from ${formatOffset(track.startOffsetSeconds)}`
									: 'Play'}<span class="sr-only">
									in {track.title}
								</span>
							</a>
						{/if}
					</div>
					<p class="text-sm text-ink-muted">
						{#if track.artist}{track.artist}{/if}{#if track.artist && track.album}
							·
						{/if}{#if track.album}{track.album}{/if}
						{#if !track.catalogue}
							<span class="tabular-nums">
								{track.artist || track.album ? '· ' : ''}starts at {formatOffset(
									track.startOffsetSeconds
								)}
							</span>
						{/if}
					</p>
				</li>
			{/each}
		</ul>
		<InfiniteScroll {list} label="tracks" />
	</section>
{/if}
