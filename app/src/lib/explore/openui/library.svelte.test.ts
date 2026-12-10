import { Renderer, type ActionEvent, type OpenUIError } from '@openuidev/svelte-lang';
import { describe, expect, it, vi } from 'vitest';
import { render } from 'vitest-browser-svelte';
import { page } from 'vitest/browser';
import { followUp } from './actions.js';
import { library } from './library.js';

type Provider = Record<string, (args: Record<string, unknown>) => Promise<unknown>>;

async function show(
	program: string,
	extra: {
		toolProvider?: Provider;
		onAction?: (e: ActionEvent) => void;
		onError?: (e: OpenUIError[]) => void;
	} = {}
) {
	return render(Renderer, { response: program, library, isStreaming: false, ...extra });
}

const rowsOfDanceTypes = [
	{ danceType: 'reel', count: 412, href: '/tunes/1' },
	{ danceType: 'jig', count: 305, href: '/tunes/2' },
	{ danceType: 'polka', count: 12, href: '//evil.com' }
];

const dashboard = `root = Stack([card, total])
rows = Query("dance_types", {}, [])
card = Card("Tunes per Dance type", [chart, table])
chart = Chart("bar", @Each(rows, "r", r.danceType), [{name: "Tunes", values: @Each(rows, "r", r.count)}])
table = Table(["Dance type", "Tunes"], @Each(rows, "r", [r.danceType, r.count]), "By Dance type", @Each(rows, "r", r.href))
total = Text("Total: " + @Sum(@Each(rows, "r", r.count)) + " Tunes")`;

describe('OpenUI library', () => {
	it('renders figures that arrive from the tool provider, as a chart, its table and links', async () => {
		const dance_types = vi.fn(async () => rowsOfDanceTypes);
		const onError = vi.fn();
		const { container } = await show(dashboard, { toolProvider: { dance_types }, onError });

		await expect.element(page.getByText('Total: 729 Tunes')).toBeVisible();
		expect(dance_types).toHaveBeenCalledOnce();

		const svg = container.querySelector('svg[role="img"]');
		expect(svg?.getAttribute('aria-label')).toContain('reel 412');
		const chartRows = [...container.querySelectorAll('table.sr-only tbody tr')].map((r) =>
			[...r.children].map((c) => c.textContent)
		);
		expect(chartRows).toEqual([
			['reel', '412'],
			['jig', '305'],
			['polka', '12']
		]);

		const visible = container.querySelector('table:not(.sr-only)')!;
		const tableRows = [...visible.querySelectorAll('tbody tr')].map((r) =>
			[...r.children].map((c) => c.textContent?.trim())
		);
		expect(tableRows).toEqual(chartRows);
		expect(visible.querySelector('caption')?.textContent).toBe('By Dance type');

		const links = [...visible.querySelectorAll('a')];
		expect(links.map((a) => a.getAttribute('href'))).toEqual(['/tunes/1', '/tunes/2']);
		expect(links[0].closest('td')).toBe(visible.querySelector('tbody tr td'));
		expect(onError).not.toHaveBeenCalledWith(expect.arrayContaining([expect.anything()]));
	});

	it('renders a line chart with several series and survives unequal lengths', async () => {
		const { container } = await show(
			`root = Stack([Chart("line", ["a", "b", "c"], [{name: "X", values: [1, 2, 3]}, {name: "Y", values: [3, 1]}])])`
		);
		await expect.element(page.getByRole('img')).toBeVisible();
		expect(container.querySelectorAll('svg polyline').length).toBeGreaterThanOrEqual(2);
		const rows = [...container.querySelectorAll('table.sr-only tbody tr')].map(
			(r) => r.textContent
		);
		expect(rows).toEqual(['a13', 'b21', 'c3–']);
	});

	it('renders text literally: no element, no markdown', async () => {
		const { container } = await show(
			`root = Stack([Text("<img src=x onerror=alert(1)> **bold**"), Heading("<b>h</b>", 1), Card("<i>t</i>", [Stat("<u>l</u>", "<s>v</s>")])])`
		);
		await expect.element(page.getByText('<img src=x onerror=alert(1)> **bold**')).toBeVisible();
		expect(container.querySelector('img, b, i, u, s, strong')).toBeNull();
		expect(container.querySelector('h2')?.textContent).toBe('<b>h</b>');
	});

	it('renders no link for an unsafe href', async () => {
		const { container } = await show(
			`root = Stack([Table(["Name"], [["a"], ["b"], ["c"]], "t", ["javascript:alert(1)", "//evil.com", "\\\\evil"])])`
		);
		await expect.element(page.getByRole('cell', { name: 'a' })).toBeVisible();
		expect(container.querySelector('a')).toBeNull();
	});

	it('runs onAction for a follow-up Button, which asks a Question', async () => {
		const onAction = vi.fn();
		await show(
			`root = Stack([Button("Compare reels", @ToAssistant("Compare reels"), "outline")])`,
			{
				onAction
			}
		);
		await page.getByRole('button', { name: 'Compare reels' }).click();
		expect(onAction).toHaveBeenCalledOnce();
		expect(onAction.mock.calls[0][0]).toMatchObject({
			type: 'continue_conversation',
			humanFriendlyMessage: 'Compare reels'
		});
		expect(followUp(onAction.mock.calls[0][0])).toBe('Compare reels');
	});

	it('does not turn the other actions into a Question', async () => {
		const onAction = vi.fn();
		await show(
			`root = Stack([Button("Open", @OpenUrl("https://evil.test")), Button("Plain"), Button("Set", @Set($x, 1))])
$x = 0`,
			{ onAction }
		);
		await page.getByRole('button', { name: 'Open' }).click();
		expect(onAction).toHaveBeenCalledOnce();
		expect(onAction.mock.calls[0][0].type).toBe('open_url');
		expect(followUp(onAction.mock.calls[0][0])).toBeUndefined();
		// a Button without an action is disabled: the library would send its label as a Question
		await expect.element(page.getByRole('button', { name: 'Plain' })).toBeDisabled();
		await page.getByRole('button', { name: 'Set' }).click();
		expect(onAction).toHaveBeenCalledOnce();
	});

	it('reports an unknown component through onError without throwing', async () => {
		const onError = vi.fn();
		await show(`root = Stack([Text("ok"), Form("x", [])])`, { onError });
		await expect.element(page.getByText('ok')).toBeVisible();
		await vi.waitFor(() => {
			const errors = onError.mock.calls.flatMap((c) => c[0] as OpenUIError[]);
			expect(errors.some((e) => e.code === 'unknown-component')).toBe(true);
		});
	});
});
