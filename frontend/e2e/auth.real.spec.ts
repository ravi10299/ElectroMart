import { test, expect } from '@playwright/test';
import { expectNoPersistentCredentials, signIn } from './auth-fixture';

/** Run only against the disposable CI database, never the shop's live account. */
test('real backend: sign in, reload, share cookies across tabs and revoke the session', async ({ page, context }) => {
  const username = process.env['ELECTROMART_E2E_USERNAME'];
  const password = process.env['ELECTROMART_E2E_PASSWORD'];
  if (!username || !password) throw new Error('Real browser tests require disposable CI account environment variables.');

  await page.goto('/login');
  const loginResponse = page.waitForResponse(response =>
    new URL(response.url()).pathname === '/api/v1/auth/login' && response.request().method() === 'POST');
  await signIn(page, username, password);
  const login = await loginResponse;
  expect(login.status()).toBe(200);
  const previousAccess = (await login.json()).data.accessToken as string;
  await expect(page).toHaveURL(/\/account$/);
  await expect(page.locator('dl').getByText(username, { exact: true })).toBeVisible();
  await expectNoPersistentCredentials(page);

  const refreshCookie = (await context.cookies()).find(cookie => cookie.name === 'refresh_token');
  expect(!!refreshCookie).toBe(true);
  expect(refreshCookie?.httpOnly).toBe(true);
  expect(refreshCookie?.sameSite).toBe('Strict');
  expect(refreshCookie?.path).toBe('/api/v1/auth');

  const refreshResponse = page.waitForResponse(response =>
    new URL(response.url()).pathname === '/api/v1/auth/refresh');
  await page.reload();
  expect((await refreshResponse).status()).toBe(200);
  await expect(page).toHaveURL(/\/account$/);
  await expect(page.locator('dl').getByText(username, { exact: true })).toBeVisible();

  const otherTab = await context.newPage();
  await otherTab.goto('/account');
  await expect(otherTab.locator('dl').getByText(username, { exact: true })).toBeVisible();
  await expectNoPersistentCredentials(otherTab);

  // Removing the CSRF cookie models an expired/restarted synchronizer session.
  // The refresh session survives; logout must renew CSRF and still revoke it.
  await context.clearCookies({ name: 'electromart_csrf_session' });
  const logoutResponse = page.waitForResponse(response =>
    new URL(response.url()).pathname === '/api/v1/auth/logout' && response.status() === 200);
  await page.getByRole('button', { name: 'Sign out', exact: true }).click();
  await logoutResponse;
  await expect(page).toHaveURL(/\/login$/);
  await expect(otherTab).toHaveURL(/\/login$/);
  expect((await context.cookies()).some(cookie => cookie.name === 'refresh_token')).toBe(false);
  await expectNoPersistentCredentials(page);

  // Assert the status only; never print or attach the captured bearer value.
  const revoked = await context.request.get('/api/v1/auth/me', {
    headers: { Authorization: `Bearer ${previousAccess}` },
  });
  expect(revoked.status()).toBe(401);
});
