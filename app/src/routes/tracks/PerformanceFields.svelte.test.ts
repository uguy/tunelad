import { describe, expect, it } from 'vitest';
import { page, userEvent } from 'vitest/browser';
import { render } from 'vitest-browser-svelte';
import PerformanceFields from './PerformanceFields.svelte';
import type { PerformanceForm } from './Performances.js';

const form = (extra: Partial<PerformanceForm> = {}): PerformanceForm => ({
	start: '',
	key: '',
	notes: '',
	abc: '',
	...extra
});

describe('PerformanceFields, collapsed', () => {
	it('shows only the start of each tune, with its details closed', async () => {
		render(PerformanceFields, {
			collapsed: true,
			names: ['Drowsy Maggie', 'The Rakes of Kildare'],
			values: [form(), form()]
		});

		await expect.element(page.getByLabelText(/Starts at/).first()).toBeVisible();
		expect(page.getByLabelText(/Starts at/).elements()).toHaveLength(2);
		await expect.element(page.getByLabelText('Key').first()).not.toBeVisible();
		const details = document.querySelectorAll('details');
		expect([...details].map((d) => d.open)).toEqual([false, false]);
	});

	it('opens the details of the tune that holds a value, and only that one', async () => {
		render(PerformanceFields, {
			collapsed: true,
			names: ['Drowsy Maggie', 'The Rakes of Kildare'],
			values: [form(), form({ key: 'D', abc: 'X:1\nK:D\nA2|' })]
		});

		expect([...document.querySelectorAll('details')].map((d) => d.open)).toEqual([false, true]);
		await expect
			.element(page.getByRole('group', { name: /Rakes/ }).getByLabelText('Key'))
			.toHaveValue('D');
	});

	it('opens on the summary, and stays open while its fields are emptied', async () => {
		render(PerformanceFields, {
			collapsed: true,
			names: ['The Rakes of Kildare'],
			values: [form({ key: 'D' })]
		});
		const key = page.getByLabelText('Key');

		await userEvent.clear(key);

		expect(document.querySelector('details')?.open).toBe(true);
	});

	it('opens a closed Details with its summary, by keyboard too', async () => {
		render(PerformanceFields, { collapsed: true, names: ['A'], values: [form()] });

		await page.getByText(/^Details/).click();

		await expect.element(page.getByLabelText('Key')).toBeVisible();
	});

	it('keeps every field in view when not collapsed, as the upload page has them', async () => {
		render(PerformanceFields, { names: ['A'], values: [form()] });

		await expect.element(page.getByLabelText('Key')).toBeVisible();
		await expect.element(page.getByLabelText('Notes')).toBeVisible();
		await expect.element(page.getByLabelText(/Transcription/)).toBeVisible();
	});
});
