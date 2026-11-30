import { test, expect } from '@playwright/test';
import { mkdir } from 'node:fs/promises';
import { resolve } from 'node:path';
import { installAuthFixture, signIn, FIXTURE_USER } from './auth-fixture';

/** Public login + disposable fixture account only. No auth traces, headers or entered passwords. */
test('responsive login and account fit desktop and mobile viewports', async ({ page, context }) => {
  await installAuthFixture(context);
  const outputDirectory = process.env['ELECTROMART_VISUAL_DIR'];
  if (outputDirectory) await mkdir(resolve(outputDirectory), { recursive: true });

  for (const viewport of [
    { name: 'desktop', width: 1440, height: 1000 },
    { name: 'mobile', width: 390, height: 844 },
  ]) {
    await page.setViewportSize({ width: viewport.width, height: viewport.height });
    await page.goto('/login');
    await expect(page.getByRole('heading', { name: 'Welcome back.', exact: true })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Sign in', exact: true })).toBeEnabled();
    await expect(page.getByLabel('Username', { exact: true })).toHaveValue('');
    await expect(page.getByLabel('Password', { exact: true })).toHaveValue('');
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    if (outputDirectory) await page.screenshot({
      path: resolve(outputDirectory, `login-${viewport.name}.png`), fullPage: true,
    });

    await signIn(page);
    await expect(page).toHaveURL(/\/account$/);
    await expect(page.locator('dl').getByText(FIXTURE_USER.username, { exact: true })).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    expect(await page.locator('input[type="password"]').count()).toBe(0);
    if (outputDirectory) await page.screenshot({
      path: resolve(outputDirectory, `account-${viewport.name}.png`), fullPage: true,
    });

    const logout = page.waitForResponse(response =>
      new URL(response.url()).pathname === '/api/v1/auth/logout' && response.status() === 200);
    await page.getByRole('button', { name: 'Sign out', exact: true }).click();
    await logout;
    await expect(page).toHaveURL(/\/login$/);
  }
});
