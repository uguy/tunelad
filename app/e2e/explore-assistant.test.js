import { expect, test } from './fixtures.js';

// UI-only tests: the REST API and the answer's event stream are mocked with page.route.
// Spec: openspec/changes/add-explore-chat-dialog (assistant). The default viewport is wide: the panel is docked.
const ALICE = { id: 'account-alice', displayName: 'Alice Liddell', admin: false };

const ANSWER = `root = Stack([heading, note, more, other])
heading = Heading("About jigs", 2)
note = Text("A jig is a dance tune in 6/8.")
more = Button("Compare reels", @ToAssistant("Compare reels"), "outline")
other = Button("Open elsewhere", @OpenUrl("https://example.test/"), "outline")`;
const BROKEN = `root = Stack([x])\nx = Gauge(3)`;

const DASHBOARDS = [
	{ id: 'one', title: 'First board', description: 'One.' },
	{ id: 'two', title: 'Second board', description: 'Two.' }
];

const sse = (...events) =>
	events.map(([type, data]) => `event: ${type}\ndata: ${JSON.stringify(data)}\n\n`).join('');
const stream = (route, ...events) =>
	route.fulfill({ contentType: 'text/event-stream', body: sse(...events) });

/**
 * `answers` maps a Question id to what its stream sends: events, or null for a stream that stays open. Posts and
 * deletes are recorded on the returned object.
 */
async function mockApi(page, { enabled = true, answers = {}, post } = {}) {
	const state = { posts: [], deleted: [], next: 0 };
	await page.route('**/api/me', (route) => route.fulfill({ json: ALICE }));
	await page.route('**/api/explore/dashboards', (route) =>
		route.fulfill({ json: enabled ? DASHBOARDS : [] })
	);
	await page.route('**/api/explore/dashboards/*', (route) => {
		const id = route.request().url().split('/').pop();
		const found = DASHBOARDS.find((d) => d.id === id);
		return found
			? route.fulfill({ json: { ...found, program: `root = Text("Figures of ${found.title}")` } })
			: route.fulfill({ status: 404 });
	});
	await page.route('**/api/explore/questions', async (route) => {
		const body = route.request().postDataJSON();
		if (body.text === '') return route.fulfill({ status: enabled ? 400 : 404 });
		state.posts.push(body);
		if (post) {
			const custom = post(body, route);
			if (custom) return custom;
		}
		const id = `q${++state.next}`;
		return route.fulfill({
			status: 201,
			headers: { Location: `/api/explore/questions/${id}` },
			json: { id, text: body.text, state: 'queued', position: 2 }
		});
	});
	await page.route('**/api/explore/questions/*/events', (route) => {
		const id = route.request().url().split('/').at(-2);
		const events = answers[id];
		return events ? stream(route, ...events) : undefined; // undefined: the request stays open
	});
	await page.route('**/api/explore/questions/*', (route) => {
		if (route.request().method() === 'DELETE') {
			state.deleted.push(route.request().url().split('/').pop());
			return route.fulfill({ json: { id: 'q1', state: 'cancelled' } });
		}
		return route.fulfill({ status: 404 });
	});
	return state;
}

const open = async (page) => {
	await page.getByRole('button', { name: 'Ask', exact: true }).click();
};
const composer = (page) => page.getByLabel('Ask about the catalogue');
const ask = async (page, text) => {
	await composer(page).fill(text);
	await composer(page).press('Enter');
};
const answered = (text) => [['answered', { text }]];
const jig = ANSWER;
const reels = ANSWER.replace('A jig is', 'Reels are not jigs, a jig is');

test('the panel opens beside the Dashboards, not modal, with the composer focused and a hint', async ({
	page
}) => {
	await mockApi(page);
	await page.goto('/explore');
	await expect(page.getByRole('aside')).toHaveCount(0);
	await open(page);

	const panel = page.getByRole('complementary', { name: 'Assistant' });
	await expect(panel).toBeVisible();
	await expect(composer(page)).toBeFocused();
	await expect(panel.getByText(/answered on its own/)).toBeVisible();
	const log = page.getByRole('log');
	await expect(log).toHaveAttribute('aria-live', 'polite');
	await expect(log).toHaveAttribute('aria-relevant', 'additions');

	// the Dashboard beside it stays usable
	await expect(page.getByText('Figures of First board')).toBeVisible();
	await page.getByRole('link', { name: 'Second board' }).click();
	await expect(page.getByText('Figures of Second board')).toBeVisible();
	await expect(panel).toBeVisible();

	await panel.getByRole('button', { name: 'Close' }).click();
	await expect(panel).toHaveCount(0);
	await expect(page.getByRole('button', { name: 'Ask', exact: true })).toBeFocused();
});

test('two turns both stay, each Question carries only its own text', async ({ page }) => {
	const state = await mockApi(page, {
		answers: { q1: answered(jig), q2: answered(reels) }
	});
	await page.goto('/explore');
	await open(page);
	await ask(page, 'What is a jig?');
	await expect(page.getByText('A jig is a dance tune in 6/8.', { exact: true })).toBeVisible();
	await ask(page, 'And reels?');
	await expect(page.getByText(/Reels are not jigs/)).toBeVisible();

	await expect(page.getByText('A jig is a dance tune in 6/8.', { exact: true })).toBeVisible();
	await expect(page.getByRole('log').getByText('What is a jig?')).toBeVisible();
	await expect(page.getByRole('log').getByText('And reels?')).toBeVisible();
	await expect(page.getByRole('button', { name: 'What is a slip jig?' })).toHaveCount(0);
	expect(state.posts).toEqual([{ text: 'What is a jig?' }, { text: 'And reels?' }]);
});

test('an example Question asks it', async ({ page }) => {
	const state = await mockApi(page, { answers: { q1: answered(jig) } });
	await page.goto('/explore');
	await open(page);
	await page.getByRole('button', { name: 'What is a slip jig?' }).click();
	await expect(page.getByText('A jig is a dance tune in 6/8.', { exact: true })).toBeVisible();
	expect(state.posts).toEqual([{ text: 'What is a slip jig?' }]);
});

test('progress and Cancel in the turn; the composer cannot send meanwhile and keeps the focus', async ({
	page
}) => {
	const state = await mockApi(page); // the stream stays open
	await page.goto('/explore');
	await open(page);
	await ask(page, 'Slow one');

	await expect(page.getByText('Waiting in the queue: position 2.')).toBeVisible();
	await expect(composer(page)).toBeFocused();
	await composer(page).fill('Another');
	await expect(page.getByRole('button', { name: 'Send' })).toBeDisabled();
	await composer(page).press('Enter');
	expect(state.posts).toHaveLength(1);

	await page.getByRole('button', { name: 'Cancel' }).click();
	await expect(page.getByText('Cancelled.')).toBeVisible();
	await expect(page.getByRole('button', { name: 'Cancel' })).toHaveCount(0);
	expect(state.deleted).toEqual(['q1']);
	await expect(page.getByRole('button', { name: 'Send' })).toBeEnabled();
});

test('the answer streams in a turn marked busy until it ends', async ({ page }) => {
	await mockApi(page, {
		answers: {
			q1: [
				['progress', { position: 0 }],
				['text', { text: ANSWER.slice(0, 40) }],
				['text', { text: ANSWER.slice(40) }],
				['answered', { text: ANSWER }]
			]
		}
	});
	await page.goto('/explore');
	await open(page);
	await ask(page, 'What is a jig?');
	await expect(page.getByRole('heading', { name: 'About jigs' })).toBeVisible();
	await expect(page.getByRole('article', { name: 'Answer to your Question' })).toHaveAttribute(
		'aria-busy',
		'false'
	);
	await expect(page.getByRole('button', { name: 'Cancel' })).toHaveCount(0);
});

test('a malformed program is repaired once inside its turn, other turns unchanged', async ({
	page
}) => {
	const state = await mockApi(page, {
		answers: { q1: answered(jig), q2: answered(BROKEN), q3: answered(reels) }
	});
	await page.goto('/explore');
	await open(page);
	await ask(page, 'First');
	await expect(page.getByText('A jig is a dance tune in 6/8.', { exact: true })).toBeVisible();
	await ask(page, 'Second');

	await expect(page.getByText(/Reels are not jigs/)).toBeVisible();
	expect(state.posts[2]).toMatchObject({ text: 'Second', repairOf: 'q2' });
	expect(state.posts[2].errors[0]).toContain('unknown-component');
	await expect(page.getByText('A jig is a dance tune in 6/8.', { exact: true })).toBeVisible();
	await expect(page.getByRole('alert')).toHaveCount(0);
});

test('a program still malformed after the repair becomes a plain message in its turn', async ({
	page
}) => {
	const state = await mockApi(page, {
		answers: { q1: answered(jig), q2: answered(BROKEN), q3: answered(BROKEN) }
	});
	await page.goto('/explore');
	await open(page);
	await ask(page, 'First');
	await expect(page.getByText('A jig is a dance tune in 6/8.', { exact: true })).toBeVisible();
	await ask(page, 'Second');

	await expect(page.getByRole('alert')).toContainText('could not be shown');
	expect(state.posts).toHaveLength(3); // one repair, no more
	await expect(page.getByText('A jig is a dance tune in 6/8.', { exact: true })).toBeVisible();
	await expect(page.getByRole('button', { name: 'Send' })).toBeDisabled(); // empty composer only
	await expect(composer(page)).toBeEnabled();
});

test('a failed Question shows the message', async ({ page }) => {
	await mockApi(page, { answers: { q1: [['failed', { text: 'The model timed out.' }]] } });
	await page.goto('/explore');
	await open(page);
	await ask(page, 'What is a jig?');
	await expect(page.getByRole('alert')).toHaveText('The model timed out.');
});

test('429 says when to try again, and 503 that the assistant is away', async ({ page }) => {
	let status = 429;
	await mockApi(page, {
		post: (body, route) =>
			route.fulfill({ status, headers: status === 429 ? { 'Retry-After': '30' } : {} })
	});
	await page.goto('/explore');
	await open(page);
	await ask(page, 'One');
	await expect(page.getByRole('alert')).toContainText('try again in 30 s');

	status = 503;
	await ask(page, 'Two');
	await expect(page.getByRole('alert').last()).toContainText('not available right now');
});

test('a follow-up button adds a turn; another action does nothing', async ({ page }) => {
	const state = await mockApi(page, { answers: { q1: answered(jig), q2: answered(reels) } });
	await page.goto('/explore');
	await open(page);
	await ask(page, 'What is a jig?');
	await expect(page.getByText('A jig is a dance tune in 6/8.', { exact: true })).toBeVisible();

	const popups = [];
	page.on('popup', (p) => popups.push(p));
	await page.getByRole('button', { name: 'Open elsewhere' }).click();
	expect(state.posts).toHaveLength(1);
	expect(popups).toHaveLength(0);
	await expect(page).toHaveURL(/\/explore$/);

	await page.getByRole('button', { name: 'Compare reels' }).click();
	await expect(page.getByText(/Reels are not jigs/)).toBeVisible();
	expect(state.posts).toEqual([{ text: 'What is a jig?' }, { text: 'Compare reels' }]);
	await expect(page.getByText('A jig is a dance tune in 6/8.', { exact: true })).toBeVisible();
});

test('the thread is forgotten after leaving the page and coming back', async ({ page }) => {
	await mockApi(page, { answers: { q1: answered(jig) } });
	await page.goto('/explore');
	await open(page);
	await ask(page, 'What is a jig?');
	await expect(page.getByText('A jig is a dance tune in 6/8.', { exact: true })).toBeVisible();

	await page.getByRole('link', { name: 'Tunes', exact: true }).first().click();
	await expect(page).toHaveURL(/\/tunes/);
	await page.goBack();
	await expect(page).toHaveURL(/\/explore/);
	await open(page);
	await expect(page.getByText('A jig is a dance tune in 6/8.', { exact: true })).toHaveCount(0);
	await expect(page.getByRole('button', { name: 'What is a slip jig?' })).toBeVisible();
});

test('nothing is shown when the assistant is off, and the page shows no error', async ({
	page
}) => {
	await mockApi(page, { enabled: false });
	await page.goto('/explore');
	await expect(page.getByText('Nothing to explore here')).toBeVisible();
	await expect(page.getByRole('button', { name: 'Ask', exact: true })).toHaveCount(0);
	await expect(composer(page)).toHaveCount(0);
	await expect(page.getByRole('alert')).toHaveCount(0);
});

test.describe('a narrow viewport', () => {
	test.use({ viewport: { width: 600, height: 800 } });

	test('the panel is a modal drawer: Escape closes it and the focus returns to Ask', async ({
		page
	}) => {
		await mockApi(page, { answers: { q1: answered(jig) } });
		await page.goto('/explore');
		const ask_ = page.getByRole('button', { name: 'Ask', exact: true });
		await ask_.click();

		const drawer = page.getByRole('dialog', { name: 'Assistant' });
		await expect(drawer).toBeVisible();
		expect(await drawer.evaluate((d) => d.matches(':modal'))).toBe(true);
		await expect(page.getByRole('complementary')).toHaveCount(0);
		await expect(composer(page)).toBeFocused();

		await ask(page, 'What is a jig?');
		await expect(page.getByText('A jig is a dance tune in 6/8.', { exact: true })).toBeVisible();
		await expect(composer(page)).toBeFocused();

		await page.keyboard.press('Escape');
		await expect(drawer).toHaveCount(0);
		await expect(ask_).toBeFocused();

		// the thread survived the closing
		await ask_.click();
		await expect(page.getByText('A jig is a dance tune in 6/8.', { exact: true })).toBeVisible();
	});

	test('resizing to a wide viewport keeps the thread', async ({ page }) => {
		await mockApi(page, { answers: { q1: answered(jig) } });
		await page.goto('/explore');
		await open(page);
		await ask(page, 'What is a jig?');
		await expect(page.getByText('A jig is a dance tune in 6/8.', { exact: true })).toBeVisible();

		await page.setViewportSize({ width: 1280, height: 800 });
		await expect(page.getByRole('complementary', { name: 'Assistant' })).toBeVisible();
		await expect(page.getByText('A jig is a dance tune in 6/8.', { exact: true })).toBeVisible();
	});
});
