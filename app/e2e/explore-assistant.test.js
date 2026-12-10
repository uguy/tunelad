import { expect, test } from './fixtures.js';

// UI-only tests: the REST API and the answer's event stream are mocked with page.route.
// Spec: openspec/changes/add-explore-generative-ui (assistant).
const ALICE = { id: 'account-alice', displayName: 'Alice Liddell', admin: false };

const ANSWER = `root = Stack([heading, note, more, other])
heading = Heading("About jigs", 2)
note = Text("A jig is a dance tune in 6/8.")
more = Button("Compare reels", @ToAssistant("Compare reels"), "outline")
other = Button("Open elsewhere", @OpenUrl("https://example.test/"), "outline")`;
const BROKEN = `root = Stack([x])\nx = Gauge(3)`;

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
	await page.route('**/api/explore/dashboards', (route) => route.fulfill({ json: [] }));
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

const ask = async (page, text) => {
	await page.getByLabel('Ask about the catalogue').fill(text);
	await page.getByRole('button', { name: 'Ask', exact: true }).click();
};

test('ask a Question: the queue position, then the answer, as a rendered program', async ({
	page
}) => {
	const state = await mockApi(page, {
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
	await expect(page.getByRole('button', { name: 'What is a slip jig?' })).toBeVisible();
	await ask(page, 'What is a jig?');

	await expect(page.getByRole('heading', { name: 'About jigs' })).toBeVisible();
	await expect(page.getByText('A jig is a dance tune in 6/8.')).toBeVisible();
	await expect(page.getByRole('button', { name: 'Cancel' })).toHaveCount(0);
	expect(state.posts).toEqual([{ text: 'What is a jig?' }]);
});

test('an example Question asks it', async ({ page }) => {
	const state = await mockApi(page, { answers: { q1: [['answered', { text: ANSWER }]] } });
	await page.goto('/explore');
	await page.getByRole('button', { name: 'What is a slip jig?' }).click();
	await expect(page.getByText('A jig is a dance tune in 6/8.')).toBeVisible();
	expect(state.posts).toEqual([{ text: 'What is a slip jig?' }]);
});

test('a queued Question shows its position and can be cancelled', async ({ page }) => {
	const state = await mockApi(page); // the stream stays open
	await page.goto('/explore');
	await ask(page, 'Slow one');

	await expect(page.getByText('Waiting in the queue: position 2.')).toBeVisible();
	await page.getByRole('button', { name: 'Cancel' }).click();

	await expect(page.getByText('Cancelled.')).toBeVisible();
	await expect(page.getByRole('button', { name: 'Cancel' })).toHaveCount(0);
	expect(state.deleted).toEqual(['q1']);
});

test('a malformed program is repaired once, with the parser errors, and the repair is shown', async ({
	page
}) => {
	const state = await mockApi(page, {
		answers: {
			q1: [['answered', { text: BROKEN }]],
			q2: [['answered', { text: ANSWER }]]
		}
	});
	await page.goto('/explore');
	await ask(page, 'What is a jig?');

	await expect(page.getByText('A jig is a dance tune in 6/8.')).toBeVisible();
	expect(state.posts).toHaveLength(2);
	expect(state.posts[1]).toMatchObject({ text: 'What is a jig?', repairOf: 'q1' });
	expect(state.posts[1].errors[0]).toContain('unknown-component');
	await expect(page.getByRole('alert')).toHaveCount(0);
});

test('a program that is still malformed after the repair becomes a plain text message', async ({
	page
}) => {
	const state = await mockApi(page, {
		answers: {
			q1: [['answered', { text: BROKEN }]],
			q2: [['answered', { text: BROKEN }]]
		}
	});
	await page.goto('/explore');
	await ask(page, 'What is a jig?');

	await expect(page.getByRole('alert')).toContainText('could not be shown');
	expect(state.posts).toHaveLength(2); // one repair, no more
	await expect(page.getByRole('button', { name: 'What is a slip jig?' })).toBeEnabled();
});

test('a failed Question shows the message', async ({ page }) => {
	await mockApi(page, { answers: { q1: [['failed', { text: 'The model timed out.' }]] } });
	await page.goto('/explore');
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
	await ask(page, 'One');
	await expect(page.getByRole('alert')).toContainText('try again in 30 s');

	status = 503;
	await ask(page, 'Two');
	await expect(page.getByRole('alert')).toContainText('not available right now');
});

test('a follow-up button asks a new Question; another action does nothing', async ({ page }) => {
	const state = await mockApi(page, {
		answers: {
			q1: [['answered', { text: ANSWER }]],
			q2: [['answered', { text: ANSWER.replace('A jig is', 'Reels are not jigs, a jig is') }]]
		}
	});
	await page.goto('/explore');
	await ask(page, 'What is a jig?');
	await expect(page.getByText('A jig is a dance tune in 6/8.')).toBeVisible();

	const popups = [];
	page.on('popup', (p) => popups.push(p));
	await page.getByRole('button', { name: 'Open elsewhere' }).click();
	expect(state.posts).toHaveLength(1);
	expect(popups).toHaveLength(0);
	await expect(page).toHaveURL(/\/explore$/);

	await page.getByRole('button', { name: 'Compare reels' }).click();
	await expect(page.getByText(/Reels are not jigs/)).toBeVisible();
	expect(state.posts).toEqual([{ text: 'What is a jig?' }, { text: 'Compare reels' }]);
	await expect(page.getByLabel('Ask about the catalogue')).toHaveValue('Compare reels');
});

test('there is no Question box when the assistant is off, and the page shows no error', async ({
	page
}) => {
	await mockApi(page, { enabled: false });
	await page.goto('/explore');
	await expect(page.getByText('Nothing to explore here')).toBeVisible();
	await expect(page.getByLabel('Ask about the catalogue')).toHaveCount(0);
	await expect(page.getByRole('alert')).toHaveCount(0);
});
