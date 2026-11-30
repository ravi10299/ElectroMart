import { test, expect } from '@playwright/test';
import { installAuthFixture, signIn, expectNoPersistentCredentials, FIXTURE_USER } from './auth-fixture';

test('browser: account display, reload restoration and logout with expired CSRF', async ({ page, context }) => {
  const fixture = await installAuthFixture(context, { logoutCsrfFailures: 1 });
  await page.goto('/login');
  await signIn(page);
  await expect(page).toHaveURL(/\/account$/);
  await expect(page.locator('dl').getByText(FIXTURE_USER.username, { exact: true })).toBeVisible();
  await expectNoPersistentCredentials(page);
  await page.reload();
  await expect(page.locator('dl').getByText(FIXTURE_USER.username, { exact: true })).toBeVisible();
  const beforeLogout = fixture.counts['logout'] ?? 0;
  const logout = page.waitForResponse(response =>
    new URL(response.url()).pathname === '/api/v1/auth/logout' && response.status() === 200);
  await page.getByRole('button', { name: 'Sign out', exact: true }).click();
  await logout;
  await expect(page).toHaveURL(/\/login$/);
  expect(fixture.counts['logout']).toBe(beforeLogout + 2);
  await expectNoPersistentCredentials(page);
});

test('browser: simultaneous tabs serialize refresh and both react to logout', async ({ page, context }) => {
  const fixture = await installAuthFixture(context, { refreshDelayMs: 120 });
  await fixture.seedSession();
  const otherTab = await context.newPage();
  await Promise.all([page.goto('/account'), otherTab.goto('/account')]);
  await expect(page.locator('dl').getByText(FIXTURE_USER.username, { exact: true })).toBeVisible();
  await expect(otherTab.locator('dl').getByText(FIXTURE_USER.username, { exact: true })).toBeVisible();
  expect(fixture.counts['refresh']).toBe(2);
  expect(fixture.maxConcurrentRefresh()).toBe(1);
  const logout = page.waitForResponse(response =>
    new URL(response.url()).pathname === '/api/v1/auth/logout' && response.status() === 200);
  await page.getByRole('button', { name: 'Sign out', exact: true }).click();
  await logout;
  await expect(page).toHaveURL(/\/login$/);
  await expect(otherTab).toHaveURL(/\/login$/);
});

test('browser: a store outage does not cause repeated refresh or server logout', async ({ page, context }) => {
  const fixture = await installAuthFixture(context, { refreshFailure: 'unavailable' });
  await fixture.seedSession();
  await page.goto('/login');
  await expect(page.getByRole('button', { name: 'Try reconnecting', exact: true })).toBeVisible();
  expect(fixture.counts['refresh']).toBe(1);
  expect(fixture.counts['logout'] ?? 0).toBe(0);
  expect((await context.cookies()).some(cookie => cookie.name === 'refresh_token')).toBe(true);
  await expectNoPersistentCredentials(page);
});

test('browser: an unknown refresh outcome cannot automatically retry the rotating credential', async ({ page, context }) => {
  const fixture = await installAuthFixture(context, { refreshFailure: 'network' });
  await fixture.seedSession();
  await page.goto('/login');
  await expect(page.getByRole('button', { name: 'Sign out existing session', exact: true })).toBeVisible();
  expect(fixture.counts['refresh']).toBe(1);
  expect(fixture.counts['logout'] ?? 0).toBe(0);
  await page.getByRole('button', { name: 'Sign out existing session', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Sign in', exact: true })).toBeEnabled();
  expect(fixture.counts['refresh']).toBe(1);
  expect(fixture.counts['logout']).toBe(1);
});

test('browser: a required password change routes to the form and ends the session on success', async ({ page, context }) => {
  const fixture = await installAuthFixture(context, { forcedPassword: true });
  await page.goto('/login');
  await signIn(page);
  await expect(page).toHaveURL(/\/account\/password$/);
  await page.getByLabel('Current password', { exact: true }).fill('Incorrect browser fixture password');
  await page.getByLabel('New password', { exact: true }).fill('A different browser fixture 2026!');
  await page.getByLabel('Confirm new password', { exact: true }).fill('A different browser fixture 2026!');
  await page.getByRole('button', { name: 'Update password', exact: true }).click();
  await expect(page.getByText('The current password is incorrect.', { exact: true })).toBeVisible();
  await expect(page).toHaveURL(/\/account\/password$/);
  await page.getByLabel('Current password', { exact: true }).fill('Browser fixture passphrase 2026!');
  await page.getByRole('button', { name: 'Update password', exact: true }).click();
  await expect(page).toHaveURL(/\/login$/);
  expect(fixture.counts['change-password']).toBe(2);
  expect((await context.cookies()).some(cookie => cookie.name === 'refresh_token')).toBe(false);
});

test('browser: reload of a temporary-password session cleans its cookie before another login', async ({ page, context }) => {
  const fixture = await installAuthFixture(context, { forcedPassword: true });
  await fixture.seedSession();
  await page.goto('/account');
  await expect(page).toHaveURL(/\/login$/);
  await expect(page.getByRole('button', { name: 'Sign in', exact: true })).toBeVisible();
  expect(fixture.counts['refresh']).toBe(1);
  expect(fixture.counts['logout']).toBe(1);
  expect((await context.cookies()).some(cookie => cookie.name === 'refresh_token')).toBe(false);
});

test('browser: failed server logout remains recoverable after the account page closes', async ({ page, context }) => {
  const fixture = await installAuthFixture(context, { logoutFailure: 'network' });
  await page.goto('/login');
  await signIn(page);
  await expect(page).toHaveURL(/\/account$/);
  const failedLogout = page.waitForEvent('requestfailed', request =>
    new URL(request.url()).pathname === '/api/v1/auth/logout');
  await page.getByRole('button', { name: 'Sign out', exact: true }).click();
  await failedLogout;
  await expect(page).toHaveURL(/\/login$/);
  await expect(page.getByRole('button', { name: 'Sign out existing session', exact: true })).toBeVisible();
  expect(fixture.counts['logout']).toBe(1);
  expect((await context.cookies()).some(cookie => cookie.name === 'refresh_token')).toBe(true);
  fixture.allowLogout();
  const logout = page.waitForResponse(response =>
    new URL(response.url()).pathname === '/api/v1/auth/logout' && response.status() === 200);
  await page.getByRole('button', { name: 'Sign out existing session', exact: true }).click();
  await logout;
  await expect(page.getByRole('button', { name: 'Sign in', exact: true })).toBeEnabled();
  expect(fixture.counts['logout']).toBe(2);
  expect((await context.cookies()).some(cookie => cookie.name === 'refresh_token')).toBe(false);
});

test('browser: missing cross-tab locks blocks sign-in without making auth requests', async ({ page, context }) => {
  const fixture = await installAuthFixture(context);
  await page.addInitScript(() => {
    Object.defineProperty(navigator, 'locks', { value: undefined });
  });
  await page.goto('/login');
  await expect(page.getByRole('button', { name: 'Sign in', exact: true })).toBeDisabled();
  await expect(page.getByText('This browser cannot coordinate sign-in safely.', { exact: false })).toBeVisible();
  expect(Object.values(fixture.counts).reduce((sum, value) => sum + value, 0)).toBe(0);
});
