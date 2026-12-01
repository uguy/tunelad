import { describe, expect, it } from 'vitest';
import { page, userEvent } from 'vitest/browser';
import { render } from 'vitest-browser-svelte';
import DialogHarness from './DialogHarness.svelte';

describe.each([
	['Dialog', false],
	['Drawer', true]
])('%s', (_name, drawer) => {
	it('opens modally, named by its title', async () => {
		render(DialogHarness, { drawer });
		await expect.element(page.getByRole('dialog')).not.toBeInTheDocument();

		await page.getByRole('button', { name: 'Open' }).click();

		const dialog = page.getByRole('dialog', { name: 'Edit' });
		await expect.element(dialog).toBeVisible();
		expect((dialog.element() as HTMLDialogElement).matches(':modal')).toBe(true);
		await expect.element(page.getByTestId('state')).toHaveTextContent('open');
	});

	it('closes on Escape and gives the focus back to what opened it', async () => {
		render(DialogHarness, { drawer });
		const opener = page.getByRole('button', { name: 'Open' });
		await opener.click();
		await expect.element(page.getByRole('dialog')).toBeVisible();

		await userEvent.keyboard('{Escape}');

		await expect.element(page.getByRole('dialog')).not.toBeInTheDocument();
		await expect.element(opener).toHaveFocus();
		await expect.element(page.getByTestId('state')).toHaveTextContent('closed');
	});

	it('closes on a click on the backdrop, not on its content', async () => {
		render(DialogHarness, { drawer });
		await page.getByRole('button', { name: 'Open' }).click();
		const dialog = page.getByRole('dialog');
		await expect.element(dialog).toBeVisible();

		await page.getByLabelText('Name').click();
		await expect.element(dialog).toBeVisible();

		// A click at the corner of the viewport lands on the backdrop, which belongs to the dialog element
		const element = dialog.element() as HTMLDialogElement;
		element.dispatchEvent(new MouseEvent('click', { bubbles: true }));
		await expect.element(dialog).not.toBeInTheDocument();
	});

	it('closes with its close button and returns the focus', async () => {
		render(DialogHarness, { drawer });
		const opener = page.getByRole('button', { name: 'Open' });
		await opener.click();

		await page.getByRole('button', { name: 'Close Edit' }).click();

		await expect.element(page.getByRole('dialog')).not.toBeInTheDocument();
		await expect.element(opener).toHaveFocus();
	});

	it('closes when its owner says so, and says it closed', async () => {
		render(DialogHarness, { drawer });
		await page.getByRole('button', { name: 'Open' }).click();
		await expect.element(page.getByRole('dialog')).toBeVisible();

		const dialog = page.getByRole('dialog').element() as HTMLDialogElement;
		dialog.close();

		await expect.element(page.getByRole('dialog')).not.toBeInTheDocument();
		await expect.element(page.getByTestId('state')).toHaveTextContent('closed');
	});

	it('moves the focus into the dialog when it opens', async () => {
		render(DialogHarness, { drawer });
		await page.getByRole('button', { name: 'Open' }).click();

		const dialog = page.getByRole('dialog').element();
		await expect.poll(() => dialog.contains(document.activeElement)).toBe(true);
	});
});
