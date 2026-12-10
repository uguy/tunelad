import { expect, test } from './fixtures.js';
import { emit, fakeLiveStream } from './live-stream.js';

// UI-only tests: the REST API is mocked with page.route. Spec: openspec/changes/add-explore-generative-ui (dashboards).
const ALICE = { id: 'account-alice', displayName: 'Alice Liddell', admin: false };
const SUMMARIES = [
	{ id: 'dance-types', title: 'Dance type distribution', description: 'Tunes per Dance type.' },
	{ id: 'keys', title: 'Keys', description: 'The usual keys.' }
];

const danceTypes = (jigs) => ({
	...SUMMARIES[0],
	layout: {
		type: 'Stack',
		props: {},
		children: [
			{ type: 'Heading', props: { text: 'Dance type distribution', level: 1 }, children: [] },
			{
				type: 'BarChart',
				props: {
					title: 'Tunes per Dance type',
					data: {
						columns: ['Dance type', 'Tunes'],
						rows: [{ cells: ['jig', jigs] }, { cells: ['reel', 1] }]
					},
					labelColumn: 'Dance type',
					valueColumn: 'Tunes'
				},
				children: []
			},
			{
				type: 'DataTable',
				props: {
					data: {
						columns: ['Tune', 'Sets'],
						rows: [{ cells: ["Cooley's", 2], href: '/tunes/tune-1' }]
					},
					columns: ['Tune', 'Sets']
				},
				children: []
			}
		]
	}
});

async function mockApi(page, { enabled = true, jigs = () => 3 } = {}) {
	const state = { reads: 0 };
	await page.route('**/api/me', (route) => route.fulfill({ json: ALICE }));
	await page.route('**/api/explore/dashboards', (route) =>
		enabled ? route.fulfill({ json: SUMMARIES }) : route.fulfill({ status: 404 })
	);
	await page.route('**/api/explore/dashboards/*', (route) => {
		state.reads++;
		return route.fulfill({ json: danceTypes(jigs()) });
	});
	await page.route('**/api/tunes/tune-1', (route) =>
		route.fulfill({ json: { id: 'tune-1', name: "Cooley's", aliases: [], danceType: 'reel' } })
	);
	return state;
}

test('open a dashboard: a chart and a table with the same counts, and a linked tune', async ({
	page
}) => {
	await mockApi(page);
	await page.goto('/explore');

	await page.getByRole('link', { name: 'Dance type distribution' }).click();
	await expect(page).toHaveURL(/\/explore\?d=dance-types$/);

	const chart = page.getByRole('img', { name: /Tunes per Dance type: jig 3, reel 1/ });
	await expect(chart).toBeVisible();
	const figures = page.getByRole('table', { name: 'Tunes per Dance type' });
	await expect(figures.getByRole('row', { name: 'jig 3' })).toHaveCount(1);
	await expect(figures.getByRole('row', { name: 'reel 1' })).toHaveCount(1);

	await page.getByRole('link', { name: "Cooley's" }).click();
	await expect(page).toHaveURL(/\/tunes\/tune-1$/);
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
	await expect(page.getByRole('img', { name: /jig 3/ })).toBeVisible();
	await expect(() => page.evaluate(() => window.__live.opened())).toPass();

	jigs = 4;
	const before = state.reads;
	await emit(page, 'set.changed', 'set-1');

	await expect(page.getByRole('img', { name: /jig 4/ })).toBeVisible();
	expect(state.reads).toBeGreaterThan(before);
});
