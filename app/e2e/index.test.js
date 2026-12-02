import { expect, test } from './fixtures.js';

test('index page has expected h1', async ({ page }) => {
	// The REST API is mocked: nobody is logged in
	await page.route('**/api/me', (route) => route.fulfill({ status: 401 }));
	await page.goto('/');
	await expect(page.getByRole('heading', { level: 1 })).toHaveText('Welcome to Tune Lad !');
});

test('unmocked API requests do not reach the backend proxy', async ({ page }) => {
	await page.goto('/');

	const status = await page.evaluate(async () => (await fetch('/api/unmocked')).status);
	expect(status).toBe(404);
});
