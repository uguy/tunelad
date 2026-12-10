import { afterEach, describe, expect, it } from 'vitest';
import { page } from 'vitest/browser';
import { render } from 'vitest-browser-svelte';
import { assistant } from '#lib/assistant.svelte.js';
import ChatPanel from './ChatPanel.svelte';

const toolProvider = {} as never;

describe('ChatPanel', () => {
	afterEach(() => assistant.clear());

	it('keeps the thread in a polite log and offers the examples while it is empty', async () => {
		render(ChatPanel, { toolProvider, examples: ['What is a slip jig?'] });

		const log = page.getByRole('log');
		await expect.element(log).toHaveAttribute('aria-live', 'polite');
		await expect.element(log).toHaveAttribute('aria-relevant', 'additions');
		await expect.element(page.getByRole('button', { name: 'What is a slip jig?' })).toBeVisible();
		await expect.element(page.getByText(/answered on its own/)).toBeVisible();
	});

	it('focuses the composer and sends nothing when it is blank', async () => {
		render(ChatPanel, { toolProvider, examples: [] });

		const composer = page.getByLabelText('Ask about the catalogue');
		await expect.element(composer).toHaveFocus();
		await expect.element(page.getByRole('button', { name: 'Send' })).toBeDisabled();
	});
});
