import { describe, expect, it, vi } from 'vitest';
import { render } from 'vitest-browser-svelte';
import { page } from 'vitest/browser';
import type { LayoutNode } from '../explore.svelte.js';
import Layout from './Layout.svelte';

const node = (type: string, props: Record<string, unknown> = {}, children: LayoutNode[] = []) => ({
	type,
	props,
	children
});
const data = {
	columns: ['Dance type', 'Tunes'],
	rows: [{ cells: ['jig', 3], href: '/tunes/t1' }, { cells: ['reel', 1] }]
};

describe('Layout', () => {
	it('renders a chart with its table of the same figures', async () => {
		const { container } = await render(Layout, {
			node: node('BarChart', {
				title: 'By type',
				data,
				labelColumn: 'Dance type',
				valueColumn: 'Tunes'
			})
		});

		expect(container.querySelector('svg[role="img"]')?.getAttribute('aria-label')).toContain(
			'jig 3'
		);
		const rows = [...container.querySelectorAll('table.sr-only tbody tr')].map(
			(r) => r.textContent
		);
		expect(rows).toEqual(['jig3', 'reel1']);
	});

	it('renders a time chart with its table', async () => {
		const { container } = await render(Layout, {
			node: node('TimeChart', {
				title: 'Per month',
				data: {
					columns: ['Month', 'Tracks'],
					rows: [{ cells: ['2026-01', 2] }, { cells: ['2026-02', 5] }]
				},
				xColumn: 'Month',
				yColumn: 'Tracks'
			})
		});

		expect(container.querySelector('svg polyline')).not.toBeNull();
		expect(container.querySelectorAll('table.sr-only tbody tr')).toHaveLength(2);
	});

	it('makes a row with an href a real link, in tables and lists', async () => {
		const { container } = await render(Layout, {
			node: node('Stack', {}, [
				node('DataTable', { data, columns: ['Dance type', 'Tunes'] }),
				node('TuneList', { data })
			])
		});

		const links = [...container.querySelectorAll('a')];
		expect(links).toHaveLength(2);
		links.forEach((a) => expect(a.getAttribute('href')).toBe('/tunes/t1'));
		await expect.element(page.getByRole('columnheader', { name: 'Tunes' })).toBeVisible();
	});

	it('does not link an href that leaves the app', async () => {
		const { container } = await render(Layout, {
			node: node('TuneList', {
				data: { columns: ['a'], rows: [{ cells: ['x'], href: 'javascript:alert(1)' }] }
			})
		});

		expect(container.querySelector('a')).toBeNull();
	});

	it('renders nothing for an unknown type or bad props, and keeps the siblings', async () => {
		const { container } = await render(Layout, {
			node: node('Stack', {}, [
				node('Script', { text: 'x' }),
				node('BarChart', { title: 'T', data: 'nope' }),
				node('Heading', { text: 5 }),
				node('Text', { text: 'still here' })
			])
		});

		expect(container.textContent?.trim()).toBe('still here');
	});

	it('shows text as plain text, never as markup', async () => {
		const { container } = await render(Layout, {
			node: node('Text', { text: '<img src=x onerror=alert(1)><b>bold</b>' })
		});

		expect(container.querySelector('img, b')).toBeNull();
		expect(container.textContent).toContain('<b>bold</b>');
	});

	it('shows a stat tile with a dash for an empty catalogue', async () => {
		await render(Layout, { node: node('StatTile', { label: 'Most common', value: '–' }) });
		await expect.element(page.getByText('Most common')).toBeVisible();
		await expect.element(page.getByText('–')).toBeVisible();
	});

	it('sends the text of a chip, and leaves chips inert without a callback', async () => {
		const options = [{ label: 'Jigs', text: 'How many jigs?' }];
		const onselect = vi.fn();
		await render(Layout, { node: node('FilterChips', { options }), onselect });
		await page.getByRole('button', { name: 'Jigs' }).click();
		expect(onselect).toHaveBeenCalledWith('How many jigs?');
	});

	it('disables chips when nothing listens', async () => {
		await render(Layout, {
			node: node('FilterChips', { options: [{ label: 'Jigs', text: 'x' }] })
		});
		await expect.element(page.getByRole('button', { name: 'Jigs' })).toBeDisabled();
	});

	it('does not throw on a node that is not one', async () => {
		const { container } = await render(Layout, { node: null as unknown as LayoutNode });
		expect(container.textContent?.trim()).toBe('');
	});
});
