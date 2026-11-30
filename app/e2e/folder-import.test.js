import { expect, test } from '@playwright/test';
import { closeSync, mkdirSync, openSync, ftruncateSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';

// UI-only tests for the track spec's "Import a directory from the UI": the REST API is mocked with page.route.
const ALICE = { id: 'account-alice', displayName: 'Alice Liddell', admin: false };

/** A directory "Live at Doolin" with three mp3 files and a cover, as a user would choose it. */
function makeDirectory(testInfo, names = ['a.mp3', 'b.mp3', 'c.mp3', 'cover.jpg']) {
	const dir = testInfo.outputPath('Live at Doolin');
	mkdirSync(dir, { recursive: true });
	for (const name of names) writeFileSync(join(dir, name), Buffer.alloc(2048));
	return dir;
}

async function mockApi(page, context) {
	await context.addCookies([
		{ name: 'XSRF-TOKEN', value: 'csrf-123', url: 'http://localhost:4173' }
	]);
	await page.route('**/api/me', (route) => route.fulfill({ json: ALICE }));
	await page.route('**/api/sets?*', (route) =>
		route.fulfill({ json: { items: [], nextCursor: null } })
	);
	await page.route('**/api/albums/search*', (route) =>
		route.fulfill({ json: { items: [], nextCursor: null } })
	);
}

/** The parts of a recorded multipart upload, by name. */
function partsOf(request) {
	const body = request.postDataBuffer().toString('latin1');
	const parts = {};
	for (const match of body.matchAll(
		/name="(\w+)"(?:; filename="[^"]*")?\r\n(?:[^\r]+\r\n)*\r\n([^\r]*)/g
	))
		parts[match[1]] = match[2];
	return parts;
}

const stored = (name) => ({ id: `track-${name}`, title: name, format: 'MP3', tags: [] });

/** Records every upload and answers each with `respond(route, request, index)`. */
async function recordUploads(page, respond) {
	const requests = [];
	await page.route('**/api/tracks', (route) => {
		if (route.request().method() !== 'POST') return route.fallback();
		requests.push(route.request());
		return respond(route, route.request(), requests.length);
	});
	return requests;
}

const created = (route, request) => {
	const name = request
		.postDataBuffer()
		.toString('latin1')
		.match(/filename="([^"]*)"/)[1];
	return route.fulfill({ status: 201, json: stored(name) });
};

async function openAndChoose(page, context, dir) {
	await mockApi(page, context);
	await page.goto('/tracks/upload');
	await page.getByLabel('Directory to import').setInputFiles(dir);
}

const queue = (page) => page.getByRole('list', { name: 'import queue' });
const item = (page, name) => queue(page).getByRole('listitem').filter({ hasText: name });

test('directory queued, non-audio ignored, one at a time', async ({ page, context }, testInfo) => {
	let inFlight = 0;
	let maxInFlight = 0;
	const requests = await recordUploads(page, async (route, request) => {
		inFlight++;
		maxInFlight = Math.max(maxInFlight, inFlight);
		await new Promise((resolve) => setTimeout(resolve, 150));
		inFlight--;
		return created(route, request);
	});
	await openAndChoose(page, context, makeDirectory(testInfo));

	await expect(queue(page).getByRole('listitem')).toHaveCount(3);
	await expect(page.getByText('1 file was ignored')).toBeVisible();
	await expect(item(page, 'a.mp3')).toContainText(/Uploading|Done/);
	await expect(page.getByText('3 of 3 uploaded')).toBeVisible();
	expect(requests).toHaveLength(3);
	expect(maxInFlight).toBe(1);
	expect(requests[0].headers()['x-xsrf-token']).toBe('csrf-123');
});

test('folder name is sent as albumHint, never as album', async ({ page, context }, testInfo) => {
	const requests = await recordUploads(page, created);
	await openAndChoose(page, context, makeDirectory(testInfo, ['a.mp3']));

	await expect(page.getByText('1 of 1 uploaded')).toBeVisible();
	const parts = partsOf(requests[0]);
	expect(parts.albumHint).toBe('Live at Doolin');
	expect(parts).not.toHaveProperty('album');
	expect(parts).not.toHaveProperty('sessionRecording');
});

test('batch Session recording with a per-file override', async ({ page, context }, testInfo) => {
	// Slow answers, so that b.mp3 is still waiting when its box is cleared
	const requests = await recordUploads(page, async (route, request) => {
		await new Promise((resolve) => setTimeout(resolve, 400));
		return created(route, request);
	});
	await mockApi(page, context);
	await page.goto('/tracks/upload');
	await page.getByLabel('These are Session recordings').check();
	await page.getByLabel('Directory to import').setInputFiles(makeDirectory(testInfo));
	await page.getByLabel('Session recording: b.mp3').uncheck();

	await expect(page.getByText('3 of 3 uploaded')).toBeVisible();
	const flags = Object.fromEntries(
		requests.map((r) => [
			r
				.postDataBuffer()
				.toString('latin1')
				.match(/filename="([^"]*)"/)[1],
			partsOf(r).sessionRecording
		])
	);
	expect(flags).toEqual({
		'Live at Doolin/a.mp3': 'true',
		'Live at Doolin/b.mp3': undefined,
		'Live at Doolin/c.mp3': 'true'
	});
});

test('file over 100 MB is rejected, the queue goes on', async ({ page, context }, testInfo) => {
	const dir = makeDirectory(testInfo, ['b.mp3']);
	const fd = openSync(join(dir, 'a-big.wav'), 'w');
	ftruncateSync(fd, 100 * 1024 * 1024 + 1);
	closeSync(fd);
	const requests = await recordUploads(page, created);
	await openAndChoose(page, context, dir);

	await expect(item(page, 'a-big.wav')).toContainText('Rejected');
	await expect(item(page, 'a-big.wav')).toContainText('larger than the 100 MB limit');
	await expect(item(page, 'b.mp3')).toContainText('Done');
	expect(requests).toHaveLength(1);
});

test('cancel an upload, the queue goes on, then retry', async ({ page, context }, testInfo) => {
	const requests = await recordUploads(page, (route, request, index) =>
		// The first request is never answered: only cancelling ends it
		index === 1 ? new Promise(() => {}) : created(route, request)
	);
	await openAndChoose(page, context, makeDirectory(testInfo, ['a.mp3', 'b.mp3']));
	await expect(item(page, 'a.mp3')).toContainText('Uploading');

	await page.getByRole('button', { name: 'Cancel a.mp3' }).click();

	await expect(item(page, 'a.mp3')).toContainText('Cancelled');
	await expect(item(page, 'b.mp3')).toContainText('Done');
	await page.getByRole('button', { name: 'Retry a.mp3' }).click();
	await expect(item(page, 'a.mp3')).toContainText('Done');
	expect(requests).toHaveLength(3);
});

test('failed item can be retried', async ({ page, context }, testInfo) => {
	await recordUploads(page, (route, request, index) =>
		index === 1 ? route.fulfill({ status: 500 }) : created(route, request)
	);
	await openAndChoose(page, context, makeDirectory(testInfo, ['a.mp3']));

	await expect(item(page, 'a.mp3')).toContainText('Failed');
	await expect(item(page, 'a.mp3')).toContainText('(500)');
	await page.getByRole('button', { name: 'Retry a.mp3' }).click();

	await expect(item(page, 'a.mp3')).toContainText('Done');
});

test('duplicate is skipped with a link, and sent anyway on request', async ({
	page,
	context
}, testInfo) => {
	const requests = await recordUploads(page, (route, request, index) =>
		index === 1
			? route.fulfill({
					status: 409,
					json: {
						status: 409,
						error: 'Conflict',
						message: 'The same audio is already stored by track track-9.'
					}
				})
			: created(route, request)
	);
	await openAndChoose(page, context, makeDirectory(testInfo, ['a.mp3', 'b.mp3']));

	await expect(item(page, 'a.mp3')).toContainText('Skipped as a duplicate');
	await expect(item(page, 'a.mp3')).toContainText('same audio exists');
	await expect(item(page, 'a.mp3').getByRole('link')).toHaveAttribute(
		'href',
		'/tracks?play=track-9'
	);
	await expect(item(page, 'b.mp3')).toContainText('Done');
	expect(partsOf(requests[0])).not.toHaveProperty('allowDuplicate');

	await page.getByRole('button', { name: 'Upload a.mp3 anyway' }).click();

	await expect(item(page, 'a.mp3')).toContainText('Done');
	expect(partsOf(requests[2]).allowDuplicate).toBe('true');
});

test('status is announced in a live region', async ({ page, context }, testInfo) => {
	await recordUploads(page, created);
	await openAndChoose(page, context, makeDirectory(testInfo, ['a.mp3']));

	await expect(page.locator('[aria-live="polite"]', { hasText: '1 of 1 uploaded' })).toBeVisible();
});
