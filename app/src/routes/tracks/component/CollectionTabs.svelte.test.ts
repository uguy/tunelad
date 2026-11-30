import { describe, expect, it } from 'vitest';
import { render } from 'vitest-browser-svelte';
import CollectionTabs from './CollectionTabs.svelte';

describe('CollectionTabs', () => {
	it('links to Favourites and Playlists, none current by default', async () => {
		const screen = await render(CollectionTabs, {});
		const nav = screen.getByRole('navigation', { name: 'collections' });
		await expect
			.element(nav.getByRole('link', { name: 'Favourites' }))
			.toHaveAttribute('href', '/tracks/favourites');
		await expect
			.element(nav.getByRole('link', { name: 'Playlists' }))
			.toHaveAttribute('href', '/tracks/playlists');
		await expect
			.element(nav.getByRole('link', { name: 'Favourites' }))
			.not.toHaveAttribute('aria-current');
	});

	it('marks the current collection', async () => {
		const screen = await render(CollectionTabs, { current: 'playlists' });
		await expect
			.element(screen.getByRole('link', { name: 'Playlists' }))
			.toHaveAttribute('aria-current', 'page');
		await expect
			.element(screen.getByRole('link', { name: 'Favourites' }))
			.not.toHaveAttribute('aria-current');
	});
});
