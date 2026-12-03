import { expect, test as base } from '@playwright/test';

export const test = base.extend({
	page: async ({ page }, use) => {
		await page.route('**/api/**', (route) => {
			if (route.request().isNavigationRequest()) return route.continue();
			return route.fulfill({ status: 404 });
		});
		await use(page);
	}
});

export { expect };
