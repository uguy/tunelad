import { describe, expect, it } from 'vitest';
import { page, userEvent } from 'vitest/browser';
import { render } from 'vitest-browser-svelte';
import { Selection } from '../selection.svelte.js';
import SelectionBar from './SelectionBar.svelte';

function selected(...ids: string[]) {
	const selection = new Selection();
	ids.forEach((id) => selection.toggle(id, ids));
	return selection;
}

describe('the selection action bar', () => {
	it('says how many are selected', async () => {
		render(SelectionBar, { selection: selected('a', 'b', 'c') });

		await expect.element(page.getByText('3 selected')).toBeVisible();
	});

	it('clears the selection with its control', async () => {
		const selection = selected('a', 'b');
		render(SelectionBar, { selection });

		await page.getByRole('button', { name: 'Clear selection' }).click();

		expect(selection.count).toBe(0);
	});

	it('clears the selection on Escape', async () => {
		const selection = selected('a', 'b');
		render(SelectionBar, { selection });

		await userEvent.keyboard('{Escape}');

		expect(selection.count).toBe(0);
	});
});
