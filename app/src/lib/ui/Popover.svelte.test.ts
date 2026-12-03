import { describe, expect, it } from 'vitest';
import { page, userEvent } from 'vitest/browser';
import { render } from 'vitest-browser-svelte';
import PopoverHarness from './PopoverHarness.svelte';

describe('Popover', () => {
	it('opens from its button, which says it opens a dialog', async () => {
		render(PopoverHarness);
		const trigger = page.getByRole('button', { name: 'Add to album' });
		await expect.element(trigger).toHaveAttribute('aria-expanded', 'false');

		await trigger.click();

		await expect.element(page.getByRole('dialog', { name: 'Add to album' })).toBeVisible();
		await expect.element(trigger).toHaveAttribute('aria-expanded', 'true');
		await expect.element(page.getByLabelText('Search')).toHaveFocus();
	});

	it('closes on Escape, returns the focus to its button, and keeps the Escape to itself', async () => {
		render(PopoverHarness);
		const trigger = page.getByRole('button', { name: 'Add to album' });
		await trigger.click();

		await userEvent.keyboard('{Escape}');

		await expect.element(page.getByRole('dialog')).not.toBeInTheDocument();
		await expect.element(trigger).toHaveFocus();
		await expect.element(page.getByTestId('escapes')).toHaveTextContent('0');
	});

	it('closes on a click outside, and its content can close it', async () => {
		render(PopoverHarness);
		await page.getByRole('button', { name: 'Add to album' }).click();
		await page.getByText('outside').click();
		await expect.element(page.getByRole('dialog')).not.toBeInTheDocument();

		await page.getByRole('button', { name: 'Add to album' }).click();
		await page.getByRole('button', { name: 'Done' }).click();
		await expect.element(page.getByRole('dialog')).not.toBeInTheDocument();
	});

	it('asks for what it lists each time it opens', async () => {
		render(PopoverHarness);
		const trigger = page.getByRole('button', { name: 'Add to album' });

		await trigger.click();
		await userEvent.keyboard('{Escape}');
		await trigger.click();

		await expect.element(page.getByTestId('opened')).toHaveTextContent('2');
	});
});
