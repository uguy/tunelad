import { expect, test } from './fixtures.js';
import { emit, fakeLiveStream } from './live-stream.js';

// UI-only tests for the track spec's "Failed identification" (Empty and failed states are shown) and the identification
// spec's "The analysis service can fail": the REST API is mocked with page.route.
const ALICE = { id: 'account-alice', displayName: 'Alice Liddell', admin: false };
const LISTED = {
	id: 'track-1',
	title: 'Knees Up',
	artist: null,
	album: null,
	format: 'MP3',
	tags: [],
	owner: { id: ALICE.id, displayName: ALICE.displayName },
	// Search results always say false: the row reads the flag from the Track whole
	identificationFailed: false
};
const PERFORMANCES = [
	{ position: 1, tuneId: 'tune-1', tuneName: "Cooley's", danceType: 'reel', startOffsetSeconds: 0 }
];
const whole = (extra = {}) => ({
	...LISTED,
	set: null,
	performances: PERFORMANCES,
	identificationFailed: false,
	...extra
});

async function open(page, context, { account = ALICE, state, retry } = {}) {
	await fakeLiveStream(page);
	await context.addCookies([
		{ name: 'XSRF-TOKEN', value: 'csrf-123', url: 'http://localhost:4173' }
	]);
	await page.route('**/api/me', (route) =>
		account ? route.fulfill({ json: account }) : route.fulfill({ status: 401 })
	);
	await page.route('**/api/tracks/*/waveform', (route) =>
		route.fulfill({ json: { status: 'FAILED', peaks: [] } })
	);
	await page.route('**/api/tracks/*/play', (route) => route.fulfill({ status: 404 }));
	await page.route('**/api/tracks/comment-counts*', (route) => route.fulfill({ json: {} }));
	await page.route('**/api/me/favourites/ids', (route) => route.fulfill({ json: [] }));
	await page.route('**/api/tracks/search*', (route) =>
		route.fulfill({ json: { items: [LISTED], nextCursor: null } })
	);
	await page.route('**/api/tracks/track-1', (route) => route.fulfill({ json: whole(state) })); // `state` is read per request
	await page.route('**/api/tracks/track-1/identification', (route) => retry(route));
	await page.goto('/tracks');
}

const row = (page) => page.getByTestId('track-track-1');

test('a failed Identification says so with Retry, and the Track stays playable', async ({
	page,
	context
}) => {
	await open(page, context, { state: { identificationFailed: true }, retry: () => {} });

	await expect(row(page).getByText('Identification failed')).toBeVisible();
	await expect(row(page).getByRole('button', { name: /Retry/ })).toBeEnabled();
	await expect(row(page).getByRole('button', { name: 'play track Knees Up button' })).toBeVisible();
});

test('Retry posts, is busy meanwhile, then the message is gone and the live update keeps it so', async ({
	page,
	context
}) => {
	const state = { identificationFailed: true };
	const posts = [];
	let release;
	const gate = new Promise((resolve) => (release = resolve));
	await open(page, context, {
		state,
		retry: async (route) => {
			posts.push(route.request().headers()['x-xsrf-token']);
			await gate;
			state.identificationFailed = false;
			return route.fulfill({ status: 202 });
		}
	});

	await row(page).getByRole('button', { name: /Retry/ }).click();
	const busy = row(page).getByRole('button', { name: 'Retrying…' });
	await expect(busy).toBeDisabled();
	await expect(busy).toHaveAttribute('aria-busy', 'true');

	release();
	await expect(row(page).getByText('Identification failed')).toHaveCount(0);
	expect(posts).toEqual(['csrf-123']);

	await emit(page, 'performance.changed', 'track-1');
	await expect(row(page).getByText('Identification failed')).toHaveCount(0);
});

test('the row follows the live update when a run fails', async ({ page, context }) => {
	const state = { identificationFailed: false };
	await open(page, context, { state, retry: () => {} });
	await expect(row(page)).toBeVisible();
	await expect(row(page).getByText('Identification failed')).toHaveCount(0);

	state.identificationFailed = true;
	await emit(page, 'performance.changed', 'track-1');

	await expect(row(page).getByText('Identification failed')).toBeVisible();
});

test('a refused Retry is reported and Retry stays', async ({ page, context }) => {
	await open(page, context, {
		state: { identificationFailed: true },
		retry: (route) => route.fulfill({ status: 403 })
	});

	await row(page).getByRole('button', { name: /Retry/ }).click();

	await expect(page.getByRole('alert')).toContainText('You may not change this track.');
	await expect(row(page).getByRole('button', { name: /Retry/ })).toBeEnabled();
});

test('an anonymous visitor sees the failure but no Retry', async ({ page, context }) => {
	await open(page, context, {
		account: null,
		state: { identificationFailed: true },
		retry: () => {}
	});

	await expect(row(page).getByText('Identification failed')).toBeVisible();
	await expect(row(page).getByRole('button', { name: /Retry/ })).toHaveCount(0);
});

test('a Track with nothing found is not shown as failed', async ({ page, context }) => {
	await open(page, context, {
		state: {
			identificationFailed: false,
			performances: [{ ...PERFORMANCES[0], identification: 'nothing_found' }]
		},
		retry: () => {}
	});

	await row(page).getByRole('button', { name: 'show track Knees Up detail button' }).click();
	await expect(row(page).getByText('Nothing found in the audio')).toBeVisible();
	await expect(row(page).getByText('Identification failed')).toHaveCount(0);
});
