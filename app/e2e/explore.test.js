import { expect, test } from './fixtures.js';
import { emit, fakeLiveStream } from './live-stream.js';

// UI-only tests: the REST API is mocked with page.route. Spec: openspec/changes/add-explore-generative-ui (dashboards).
const ALICE = { id: 'account-alice', displayName: 'Alice Liddell', admin: false };
const SUMMARIES = [
	{ id: 'dance-types', title: 'Dance type distribution', description: 'Tunes per Dance type.' },
	{ id: 'keys', title: 'Keys', description: 'The usual keys.' }
];

const PROGRAM = `root = Stack([card, total])
rows = Query("dance_types", {}, [])
card = Card("Tunes per Dance type", [chart, table])
chart = Chart("bar", @Each(rows, "r", r["Dance type"]), [{name: "Tunes", values: @Each(rows, "r", r["Tunes"])}])
table = Table(["Dance type", "Tunes"], @Each(rows, "r", [r["Dance type"], r["Tunes"]]), "Tunes per Dance type", @Each(rows, "r", r["href"]))
total = Text("Total: " + @Sum(@Each(rows, "r", r["Tunes"])) + " Tunes")`;

const danceRows = (jigs) => [
	{ 'Dance type': 'jig', Tunes: jigs, href: '/tunes/tune-1' },
	{ 'Dance type': 'reel', Tunes: 1, href: '/tunes/tune-2' }
];

async function mockApi(page, { enabled = true, jigs = () => 3, query } = {}) {
	const state = { reads: 0, queries: 0 };
	await page.route('**/api/me', (route) => route.fulfill({ json: ALICE }));
	await page.route('**/api/explore/dashboards', (route) =>
		enabled ? route.fulfill({ json: SUMMARIES }) : route.fulfill({ status: 404 })
	);
	await page.route('**/api/explore/dashboards/*', (route) => {
		state.reads++;
		const id = route.request().url().split('/').pop();
		return id === 'dance-types'
			? route.fulfill({ json: { ...SUMMARIES[0], program: PROGRAM } })
			: route.fulfill({ status: 404 });
	});
	await page.route('**/api/explore/queries/dance_types', (route) => {
		state.queries++;
		return query ? query(route) : route.fulfill({ json: danceRows(jigs()) });
	});
	await page.route('**/api/tunes/tune-1', (route) =>
		route.fulfill({ json: { id: 'tune-1', name: "Cooley's", aliases: [], danceType: 'reel' } })
	);
	return state;
}

test('open a dashboard: a chart and a table with the same counts, a total and a linked tune', async ({
	page
}) => {
	await mockApi(page);
	await page.goto('/explore');

	await page.getByRole('link', { name: 'Dance type distribution' }).click();
	await expect(page).toHaveURL(/\/explore\?d=dance-types$/);

	await expect(page.getByText('Total: 4 Tunes')).toBeVisible();
	const chart = page.getByRole('img', { name: /jig 3, reel 1/ });
	await expect(chart).toBeVisible();
	const figures = page.getByRole('table', { name: 'Tunes per Dance type' });
	await expect(figures.getByRole('row', { name: 'jig 3' })).toHaveCount(1);
	await expect(figures.getByRole('row', { name: 'reel 1' })).toHaveCount(1);
	// the chart's own hidden table holds the same figures
	await expect(page.getByRole('row', { name: 'jig 3' })).toHaveCount(2);

	await page.getByRole('link', { name: 'jig' }).click();
	await expect(page).toHaveURL(/\/tunes\/tune-1$/);
});

test('an unknown dashboard in the address shows the not-found state', async ({ page }) => {
	await mockApi(page);
	await page.goto('/explore?d=nope');
	await expect(page.getByRole('alert')).toHaveText('There is no such dashboard.');
});

test('a failing query shows a message, and Retry reads it again', async ({ page }) => {
	let failing = true;
	const state = await mockApi(page, {
		query: (route) =>
			failing ? route.fulfill({ status: 500 }) : route.fulfill({ json: danceRows(3) })
	});
	await page.goto('/explore?d=dance-types');

	const alert = page.getByRole('alert');
	await expect(alert).toContainText('The figures could not be loaded');
	await expect(alert).toContainText('500');

	failing = false;
	const before = state.queries;
	await alert.getByRole('button', { name: 'Retry' }).click();
	await expect(page.getByText('Total: 4 Tunes')).toBeVisible();
	expect(state.queries).toBeGreaterThan(before);
	await expect(page.getByRole('alert')).toHaveCount(0);
});

test('the Explore link is in the header when the feature is on', async ({ page }) => {
	await mockApi(page);
	await page.goto('/sets');
	await expect(
		page.getByRole('navigation').getByRole('link', { name: 'Explore' }).first()
	).toBeAttached();
});

test('the Explore link is hidden, with no error, when the server answers 404', async ({ page }) => {
	await mockApi(page, { enabled: false });
	await page.route('**/api/sets?*', (route) =>
		route.fulfill({ json: { items: [], nextCursor: null } })
	);
	await page.goto('/sets');

	await expect(page.getByRole('link', { name: 'Artists' }).first()).toBeAttached();
	await expect(page.getByRole('link', { name: 'Explore' })).toHaveCount(0);
	await expect(page.getByRole('alert')).toHaveCount(0);
});

test('an open dashboard refreshes its figures on a live event', async ({ page }) => {
	let jigs = 3;
	const state = await mockApi(page, { jigs: () => jigs });
	await fakeLiveStream(page);
	await page.goto('/explore?d=dance-types');
	await expect(page.getByText('Total: 4 Tunes')).toBeVisible();
	await expect(() => page.evaluate(() => window.__live.opened())).toPass();

	jigs = 4;
	const before = state.queries;
	await emit(page, 'set.changed', 'set-1');

	await expect(page.getByText('Total: 5 Tunes')).toBeVisible();
	await expect(page.getByRole('img', { name: /jig 4/ })).toBeVisible();
	expect(state.queries).toBeGreaterThan(before);
});
