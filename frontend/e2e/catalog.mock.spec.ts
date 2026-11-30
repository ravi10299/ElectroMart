import { test, expect } from '@playwright/test';
import { mkdir } from 'node:fs/promises';
import { resolve } from 'node:path';
import { fillProduct, installCatalogFixture, expectNoPageOverflow } from './catalog-fixture';

test('catalogue: create, search, inspect, edit and deactivate a product with string identifiers', async ({ page, context }) => {
  const fixture = await installCatalogFixture(context);
  await page.goto('/catalog/products');
  await page.getByRole('button', { name: 'Add product', exact: true }).click();
  await fillProduct(page);
  await page.getByRole('button', { name: 'Create product', exact: true }).click();
  await expect(page.getByRole('dialog')).toBeHidden();
  await page.getByLabel('Search products', { exact: true }).fill('LED-CATALOG-NEW');
  await page.getByRole('button', { name: 'Search', exact: true }).click();
  await expect(page.getByRole('cell', { name: 'LED-CATALOG-NEW', exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'View New catalogue bulb', exact: true }).click();
  await expect(page.getByRole('dialog').getByText('12 months', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Close details', exact: true }).click();
  await page.getByRole('button', { name: 'Edit New catalogue bulb', exact: true }).click();
  await expect(page.getByRole('combobox', { name: 'Base unit', exact: true })).toBeDisabled();
  await page.getByLabel('Product name', { exact: true }).fill('Updated catalogue bulb');
  await page.getByRole('button', { name: 'Save changes', exact: true }).click();
  await expect(page.getByRole('dialog')).toBeHidden();
  await page.getByRole('button', { name: 'Deactivate Updated catalogue bulb', exact: true }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Deactivate', exact: true }).click();
  await expect(page.getByRole('row').filter({ hasText: 'LED-CATALOG-NEW' }).getByText('Inactive', { exact: true })).toBeVisible();
  const write = fixture.writes.find(item => item.kind === 'products' && item.method === 'PUT');
  expect(write?.ifMatch).toBe('"0"');
  expect(typeof write?.body['baseUnitId']).toBe('string');
  expect(Object.keys(write?.body ?? {})).not.toContain('version');
  expect(Object.keys(write?.body ?? {})).not.toContain('shopId');
});

test('catalogue: version conflict preserves the form until explicit reload', async ({ page, context }) => {
  const fixture = await installCatalogFixture(context);
  await page.goto('/catalog/products');
  await page.getByRole('button', { name: 'Edit LED bulb', exact: true }).click();
  await page.getByLabel('Product name', { exact: true }).fill('Unsaved local name');
  fixture.conflictNextProductUpdate();
  await page.getByRole('button', { name: 'Save changes', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('Someone updated this record');
  await expect(page.getByLabel('Product name', { exact: true })).toHaveValue('Unsaved local name');
  await expect(page.getByRole('button', { name: 'Save changes', exact: true })).toBeDisabled();
  await page.getByRole('button', { name: 'Reload latest', exact: true }).click();
  await expect(page.getByLabel('Product name', { exact: true })).toHaveValue('LED bulb updated elsewhere');
  await page.getByLabel('Product name', { exact: true }).fill('Corrected catalogue name');
  await page.getByRole('button', { name: 'Save changes', exact: true }).click();
  await expect(page.getByRole('button', { name: 'View Corrected catalogue name', exact: true })).toBeVisible();
  expect(fixture.writes.filter(item => item.method === 'PUT').map(item => item.ifMatch)).toEqual(['"0"', '"1"']);
});

test('catalogue: an uncertain save is checked instead of automatically submitted again', async ({ page, context }) => {
  const fixture = await installCatalogFixture(context);
  fixture.makeNextCreateUnconfirmed();
  await page.goto('/catalog/products');
  await page.getByRole('button', { name: 'Add product', exact: true }).click();
  await fillProduct(page);
  await page.getByRole('button', { name: 'Create product', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('could not be confirmed');
  await expect(page.getByRole('button', { name: 'Create product', exact: true })).toBeDisabled();
  await page.getByRole('button', { name: 'Close and check catalogue', exact: true }).click();
  await expect(page.getByRole('button', { name: 'View New catalogue bulb', exact: true })).toBeVisible();
  expect(fixture.writes.filter(item => item.kind === 'products' && item.method === 'POST')).toHaveLength(1);
});

test('catalogue: referenced masters cannot deactivate', async ({ page, context }) => {
  const fixture = await installCatalogFixture(context);
  await page.goto('/catalog/categories');
  await page.getByRole('button', { name: 'Deactivate Lighting', exact: true }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Deactivate', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('a product uses this record');
  expect(fixture.rows.categories[0].active).toBe(true);
});

test('catalogue: cashier has a safe active view with no edit actions or invented prices', async ({ page, context }) => {
  const fixture = await installCatalogFixture(context, { cashier: true });
  await page.goto('/catalog/products');
  await expect(page.getByRole('button', { name: 'View LED bulb', exact: true })).toBeVisible();
  await expect(page.getByText('Archived bulb', { exact: true })).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Add product', exact: true })).toHaveCount(0);
  await expect(page.getByRole('button', { name: /^Edit / })).toHaveCount(0);
  await expect(page.getByRole('combobox', { name: 'Status', exact: true })).toHaveCount(0);
  await page.getByRole('button', { name: 'View LED bulb', exact: true }).click();
  await expect(page.getByRole('dialog').getByText('9405', { exact: true })).toBeVisible();
  expect(fixture.writes).toHaveLength(0);
});

test('catalogue: tax rates preserve decimal precision and validate effective dates', async ({ page, context }) => {
  const fixture = await installCatalogFixture(context);
  await page.goto('/catalog/tax-rates');
  await page.getByRole('button', { name: 'Add tax rate', exact: true }).click();
  await page.getByLabel('Code', { exact: true }).fill('NEW_TEST_RATE');
  await page.getByLabel('Rate (%)', { exact: true }).fill('100.0001');
  await page.getByLabel('Effective from', { exact: true }).fill('2026-11-30');
  await page.getByLabel('Effective to (optional)', { exact: true }).fill('2026-11-29');
  await page.getByRole('button', { name: 'Create tax rate', exact: true }).click();
  await expect(page.getByText('The end date must be on or after the start date.', { exact: true })).toBeVisible();
  expect(fixture.writes).toHaveLength(0);
  await page.getByLabel('Rate (%)', { exact: true }).fill('0.0001');
  await page.getByLabel('Effective to (optional)', { exact: true }).fill('2026-12-31');
  await page.getByRole('button', { name: 'Create tax rate', exact: true }).click();
  await expect(page.getByRole('cell', { name: '0.0001%', exact: true })).toBeVisible();
  expect(fixture.writes[0].body['rate']).toBe('0.0001');
});

test('catalogue: desktop and mobile lists and product form stay within the viewport', async ({ page, context }) => {
  await installCatalogFixture(context);
  const directory = process.env['ELECTROMART_VISUAL_DIR'];
  if (directory) await mkdir(resolve(directory), { recursive: true });
  for (const viewport of [{ name: 'desktop', width: 1440, height: 1000 }, { name: 'mobile', width: 390, height: 844 }]) {
    await page.setViewportSize(viewport);
    await page.goto('/catalog/products');
    await expect(page.getByRole('button', { name: 'View LED bulb', exact: true })).toBeVisible();
    await expectNoPageOverflow(page);
    if (directory) await page.screenshot({ path: resolve(directory, `catalogue-${viewport.name}.png`), fullPage: true, animations: 'disabled' });
    if (viewport.name === 'mobile') {
      const tableRegion = page.getByRole('region', { name: 'Product table', exact: true });
      await expect(page.getByText('Swipe or scroll horizontally for all columns and actions. Keyboard: focus the table and use ← / →.', { exact: true })).toBeVisible();
      expect(await tableRegion.evaluate(element => element.scrollWidth > element.clientWidth)).toBe(true);
      await tableRegion.focus();
      await page.keyboard.press('ArrowRight');
      await expect.poll(() => tableRegion.evaluate(element => element.scrollLeft)).toBeGreaterThan(0);
      await tableRegion.evaluate(element => { element.scrollLeft = 0; (element as HTMLElement).blur(); });
    }
    await page.getByRole('button', { name: 'Add product', exact: true }).click();
    await expect(page.getByRole('dialog')).toBeVisible();
    await expect.poll(() => page.getByRole('dialog').evaluate(element =>
      element.getAnimations({ subtree: true }).filter(animation => animation.playState === 'running').length)).toBe(0);
    await expectNoPageOverflow(page);
    if (directory) await page.screenshot({ path: resolve(directory, `product-form-${viewport.name}.png`), fullPage: true, animations: 'disabled' });
    await page.getByRole('button', { name: 'Cancel', exact: true }).click();
  }
});
