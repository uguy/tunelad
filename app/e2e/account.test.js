import { expect, test } from '@playwright/test';

// UI-only tests: the REST API is mocked with page.route; GET /api/me answers 401 to anonymous visitors.
const ALICE = { id: 'account-alice', displayName: 'Alice Liddell', admin: false };
const TRACK = {
	id: 'track-1',
	title: 'Knees Up',
	description: 'A reel and a song',
	artist: null,
	album: null,
	format: 'MP3',
	tags: [],
	owner: ALICE
};

const anonymous = (route) => route.fulfill({ status: 401 });
const loggedInAsAlice = (route) => route.fulfill({ json: ALICE });

test.beforeEach(async ({ page }) => {
	await page.route('**/api/tracks/search*', (route) =>
		route.fulfill({ json: { items: [TRACK], nextCursor: null } })
	);
	// Waveforms are not under test here: an empty one, as for a track whose waveform failed
	await page.route('**/api/tracks/*/waveform', (route) =>
		route.fulfill({ json: { status: 'FAILED', peaks: [] } })
	);
});

// --- Requirement: Login state in the header --------------------------------------------------

test('anonymous visitor', async ({ page }) => {
	await page.route('**/api/me', anonymous);
	await page.goto('/');

	await expect(page.getByRole('link', { name: 'Log in' })).toHaveAttribute('href', '/login');
	await expect(page.getByRole('menuitem', { name: 'Log out' })).toHaveCount(0);
	await expect(page.getByRole('banner').getByRole('button', { name: 'Account' })).toHaveCount(0);
});

test('logged-in user', async ({ page }) => {
	await page.route('**/api/me', loggedInAsAlice);
	await page.goto('/');

	// The account menu button is labelled with the name; the mobile menu repeats it, hidden at this width
	await expect(
		page
			.getByRole('banner')
			.getByRole('button', { name: 'Alice Liddell' })
			.filter({ visible: true })
	).toBeVisible();
	await expect(page.getByRole('link', { name: 'Log in' })).toHaveCount(0);
});

test('account menu', async ({ page }) => {
	await page.route('**/api/me', loggedInAsAlice);
	await page.goto('/');

	await page.getByRole('banner').getByRole('button', { name: 'Alice Liddell' }).click();

	const menu = page.getByRole('menu');
	await expect(menu.getByRole('menuitem', { name: 'Account' })).toHaveAttribute('href', '/account');
	await expect(menu.getByRole('menuitem', { name: 'Favourites' })).toHaveAttribute(
		'href',
		'/tracks/favourites'
	);
	await expect(menu.getByRole('menuitem', { name: 'Playlists' })).toHaveAttribute(
		'href',
		'/tracks/playlists'
	);
	await expect(menu.getByRole('menuitem', { name: 'Log out' })).toBeVisible();
});

test('log out from the header', async ({ page, context }) => {
	await page.route('**/api/me', loggedInAsAlice);
	await context.addCookies([
		{ name: 'XSRF-TOKEN', value: 'csrf-123', url: 'http://localhost:4173' }
	]);
	let logout;
	await page.route('**/logout', (route) => {
		logout = route.request();
		return route.fulfill({ status: 200, contentType: 'text/html', body: '<p>Logged out</p>' });
	});
	await page.goto('/');

	await page.getByRole('banner').getByRole('button', { name: 'Alice Liddell' }).click();
	await page.getByRole('menuitem', { name: 'Log out' }).click();

	await expect(page.getByText('Logged out')).toBeVisible();
	expect(logout.method()).toBe('POST');
	expect(logout.postData()).toContain('_csrf=csrf-123');
});

// --- Requirement: Log in through an OpenID Connect provider ---------------------------------

const KEYCLOAK = { id: 'keycloak', name: 'Keycloak' };

test('provider list', async ({ page }) => {
	await page.route('**/api/me', anonymous);
	await page.route('**/api/login-providers', (route) => route.fulfill({ json: [KEYCLOAK] }));
	await page.goto('/login');

	// In the application's layout, with its header
	await expect(page.getByRole('banner').getByRole('link', { name: 'Tracks' })).toBeVisible();
	await expect(page.getByRole('link', { name: 'Continue with Keycloak' })).toHaveAttribute(
		'href',
		'/oauth2/authorization/keycloak'
	);
});

test('start a login from the login page', async ({ page }) => {
	await page.route('**/api/me', anonymous);
	await page.route('**/api/login-providers', (route) => route.fulfill({ json: [KEYCLOAK] }));
	await page.route('**/oauth2/authorization/keycloak', (route) =>
		route.fulfill({ status: 200, contentType: 'text/html', body: '<p>Keycloak login</p>' })
	);
	await page.goto('/login');

	await page.getByRole('link', { name: 'Continue with Keycloak' }).click();

	await expect(page.getByText('Keycloak login')).toBeVisible();
});

test('no provider configured', async ({ page }) => {
	await page.route('**/api/me', anonymous);
	await page.route('**/api/login-providers', (route) => route.fulfill({ json: [] }));
	await page.goto('/login');

	await expect(page.getByText('No login provider is configured.')).toBeVisible();
});

test('the header link opens the login page', async ({ page }) => {
	await page.route('**/api/me', anonymous);
	await page.route('**/api/login-providers', (route) => route.fulfill({ json: [KEYCLOAK] }));
	await page.goto('/');

	await page.getByRole('link', { name: 'Log in' }).click();

	await expect(page).toHaveURL(/\/login$/);
	await expect(page.getByRole('link', { name: 'Continue with Keycloak' })).toBeVisible();
});

// --- Requirement: Show who uploaded each track (track spec) ----------------------------------

test('uploader shown in the list', async ({ page }) => {
	await page.route('**/api/me', anonymous);
	await page.goto('/tracks');
	await page.getByRole('button', { name: /detail button/ }).click();

	await expect(page.getByTestId('track-owner')).toHaveText('Owner: Alice Liddell');
});
