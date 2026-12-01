import { describe, expect, it, vi } from 'vitest';
import { page, userEvent } from 'vitest/browser';
import { render } from 'vitest-browser-svelte';
import SuggestInput from './SuggestInput.svelte';

describe('SuggestInput', () => {
	it('offers what is suggested for the typed text, as the options of its list', async () => {
		const suggest = vi.fn(async (typed: string) => (typed ? [`${typed} one`, `${typed} two`] : []));
		render(SuggestInput, { suggest, 'aria-label': 'Album' });

		await userEvent.type(page.getByLabelText('Album'), 'Play');

		await vi.waitFor(() => {
			const input = page.getByLabelText('Album').element() as HTMLInputElement;
			const options = [...(input.list?.options ?? [])].map((o) => o.value);
			expect(options).toEqual(['Play one', 'Play two']);
		});
	});

	it('still takes any text when the suggestions fail', async () => {
		const suggest = vi.fn(async () => {
			throw new Error('offline');
		});
		render(SuggestInput, { suggest, 'aria-label': 'Album' });

		await userEvent.type(page.getByLabelText('Album'), 'Anything');

		await expect.element(page.getByLabelText('Album')).toHaveValue('Anything');
	});
});
