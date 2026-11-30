<script lang="ts">
	import { resolve } from '$app/paths';

	/** The collection segments; `current` marks the one whose page is shown. */
	let { current }: { current?: 'favourites' | 'playlists' } = $props();

	const links = [
		{ id: 'favourites', path: '/tracks/favourites', label: 'Favourites' },
		{ id: 'playlists', path: '/tracks/playlists', label: 'Playlists' }
	] as const;
</script>

<nav
	aria-label="collections"
	class="inline-flex divide-x divide-line overflow-hidden rounded-md border border-line bg-surface text-sm font-medium"
>
	{#each links as link (link.id)}
		<a
			href={resolve(link.path)}
			aria-current={current === link.id ? 'page' : undefined}
			class="px-4 py-1.5 transition-colors {current === link.id
				? 'bg-accent-soft text-accent-ink'
				: 'text-ink hover:bg-canvas'}"
		>
			{link.label}
		</a>
	{/each}
</nav>
