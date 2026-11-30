import { test, expect, type Page } from '@playwright/test';
import { signIn, expectNoPersistentCredentials } from './auth-fixture';
import { selectReference } from './catalog-fixture';

type CreatedRecord = { id: string; version: string; active: boolean } & Record<string, unknown>;

async function createMaster(page: Page, kind: string, section: string, singular: string,
  fill: () => Promise<void>): Promise<CreatedRecord> {
  await page.getByRole('link', { name: section, exact: true }).click();
  await page.getByRole('button', { name: `Add ${singular}`, exact: true }).click();
  await fill();
  const response = page.waitForResponse(result => new URL(result.url()).pathname === `/api/v1/${kind}`
    && result.request().method() === 'POST');
  await page.getByRole('button', { name: `Create ${singular}`, exact: true }).click();
  const created = await response;
  expect(created.status()).toBe(200);
  const record = (await created.json()).data as CreatedRecord;
  expect(typeof record.id).toBe('string');
  expect(typeof record.version).toBe('string');
  await expect(page.getByRole('dialog')).toBeHidden();
  return record;
}

/** Only run against the disposable CI database, never an existing shop's data. */
test('real catalogue: create masters and product, search, resolve a concurrent edit, and deactivate', async ({ page, context }) => {
  test.setTimeout(120_000);
  const username = process.env['ELECTROMART_E2E_USERNAME'];
  const password = process.env['ELECTROMART_E2E_PASSWORD'];
  if (!username || !password) throw new Error('Real catalogue tests require disposable CI account environment variables.');
  const suffix = Date.now().toString(36).toUpperCase();
  const categoryName = `CI category ${suffix}`;
  const brandName = `CI brand ${suffix}`;
  const unitName = `CI piece ${suffix}`;
  const unitCode = `CI_${suffix}`;
  const taxCode = `CI_TAX_${suffix}`;
  const sku = `CI-LED-${suffix}`;
  const productName = `CI catalogue bulb ${suffix}`;
  let currentBearer = '';
  page.on('request', request => {
    if (/^\/api\/v1\/(products|categories|brands|units|tax-rates)(\/|$)/.test(new URL(request.url()).pathname)) {
      currentBearer = request.headers()['authorization'] ?? currentBearer;
    }
  });

  await page.goto('/login');
  await signIn(page, username, password);
  await expect(page).toHaveURL(/\/account$/);
  await page.goto('/catalog/products');
  await expect(page.getByRole('heading', { name: 'Products', exact: true })).toBeVisible();

  const category = await createMaster(page, 'categories', 'Categories', 'category', async () => {
    await page.getByLabel('Name', { exact: true }).fill(categoryName);
  });
  const brand = await createMaster(page, 'brands', 'Brands', 'brand', async () => {
    await page.getByLabel('Name', { exact: true }).fill(brandName);
  });
  const unit = await createMaster(page, 'units', 'Units', 'unit', async () => {
    await page.getByLabel('Name', { exact: true }).fill(unitName);
    await page.getByLabel('Code', { exact: true }).fill(unitCode);
  });
  const tax = await createMaster(page, 'tax-rates', 'Tax rates', 'tax rate', async () => {
    await page.getByLabel('Code', { exact: true }).fill(taxCode);
    await page.getByLabel('Rate (%)', { exact: true }).fill('12.3456');
    await page.getByLabel('Effective from', { exact: true }).fill('2026-01-01');
  });
  expect(tax['rate']).toBe('12.3456');

  await page.getByRole('link', { name: 'Products', exact: true }).click();
  await page.getByRole('button', { name: 'Add product', exact: true }).click();
  await page.getByLabel('SKU', { exact: true }).fill(sku);
  await page.getByLabel('Product name', { exact: true }).fill(productName);
  await selectReference(page, 'Category', categoryName, categoryName);
  await selectReference(page, 'Brand (optional)', brandName, brandName);
  await selectReference(page, 'Base unit', unitCode, `${unitName} (${unitCode})`);
  await selectReference(page, 'Tax rate', taxCode, `${taxCode} · 12.3456% · 2026-01-01 onward`);
  await page.getByLabel('HSN (optional)', { exact: true }).fill('9405');
  await page.getByLabel('Warranty (months)', { exact: true }).fill('12');
  const createdResponse = page.waitForResponse(result => new URL(result.url()).pathname === '/api/v1/products'
    && result.request().method() === 'POST');
  await page.getByRole('button', { name: 'Create product', exact: true }).click();
  const created = await createdResponse;
  expect(created.status()).toBe(200);
  const product = (await created.json()).data as CreatedRecord;
  expect(product).toMatchObject({ sku, categoryId: category.id, brandId: brand.id,
    baseUnitId: unit.id, taxRateId: tax.id, taxRate: '12.3456' });
  await expect(page.getByRole('dialog')).toBeHidden();
  await page.getByLabel('Search products', { exact: true }).fill(sku);
  await page.getByRole('button', { name: 'Search', exact: true }).click();
  await expect(page.getByRole('cell', { name: sku, exact: true })).toBeVisible();

  // Use the same real session to simulate another editor committing first.
  // Captured bearer values stay in memory and are never printed or attached.
  await page.getByRole('button', { name: `Edit ${productName}`, exact: true }).click();
  await expect(page.getByRole('combobox', { name: 'Base unit', exact: true })).toBeDisabled();
  await page.getByLabel('Product name', { exact: true }).fill(`${productName} local`);
  const competingName = `${productName} concurrent`;
  const competing = await context.request.put(`/api/v1/products/${product.id}`, {
    headers: { Authorization: currentBearer, 'If-Match': `"${product.version}"` },
    data: { sku, name: competingName, categoryId: category.id, brandId: brand.id,
      baseUnitId: unit.id, taxRateId: tax.id, hsn: '9405', warrantyMonths: 12 },
  });
  expect(competing.status()).toBe(200);
  const current = (await competing.json()).data as CreatedRecord;
  const staleResponse = page.waitForResponse(result => new URL(result.url()).pathname === `/api/v1/products/${product.id}`
    && result.request().method() === 'PUT');
  await page.getByRole('button', { name: 'Save changes', exact: true }).click();
  expect((await staleResponse).status()).toBe(409);
  await expect(page.getByRole('alert')).toContainText('Someone updated this record');
  await expect(page.getByLabel('Product name', { exact: true })).toHaveValue(`${productName} local`);
  await expect(page.getByRole('button', { name: 'Save changes', exact: true })).toBeDisabled();
  await page.getByRole('button', { name: 'Reload latest', exact: true }).click();
  await expect(page.getByLabel('Product name', { exact: true })).toHaveValue(competingName);
  const finalName = `${productName} checked`;
  await page.getByLabel('Product name', { exact: true }).fill(finalName);
  const savedResponse = page.waitForResponse(result => new URL(result.url()).pathname === `/api/v1/products/${product.id}`
    && result.request().method() === 'PUT');
  await page.getByRole('button', { name: 'Save changes', exact: true }).click();
  const saved = await savedResponse;
  expect(saved.status()).toBe(200);
  expect(saved.request().headers()['if-match']).toBe(`"${current.version}"`);
  await expect(page.getByRole('dialog')).toBeHidden();
  await expect(page.getByRole('button', { name: `View ${finalName}`, exact: true })).toBeVisible();

  // An active product prevents deactivating its master reference.
  await page.getByRole('link', { name: 'Categories', exact: true }).click();
  await page.getByRole('button', { name: `Deactivate ${categoryName}`, exact: true }).click();
  const blockedResponse = page.waitForResponse(result => new URL(result.url()).pathname === `/api/v1/categories/${category.id}/deactivate`);
  await page.getByRole('dialog').getByRole('button', { name: 'Deactivate', exact: true }).click();
  expect((await blockedResponse).status()).toBe(409);
  await expect(page.getByRole('alert')).toContainText('a product uses this record');

  await page.getByRole('link', { name: 'Products', exact: true }).click();
  await page.getByRole('button', { name: `Deactivate ${finalName}`, exact: true }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Deactivate', exact: true }).click();
  await expect(page.getByRole('row').filter({ hasText: sku }).getByText('Inactive', { exact: true })).toBeVisible();
  await expect(page.getByRole('button', { name: `Edit ${finalName}`, exact: true })).toBeDisabled();
  await page.getByRole('link', { name: 'Categories', exact: true }).click();
  await page.getByRole('button', { name: `Deactivate ${categoryName}`, exact: true }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Deactivate', exact: true }).click();
  await expect(page.getByRole('row').filter({ hasText: categoryName }).getByText('Inactive', { exact: true })).toBeVisible();

  await expectNoPersistentCredentials(page);
  await page.getByRole('link', { name: 'My account', exact: true }).click();
  await page.getByRole('button', { name: 'Sign out', exact: true }).click();
  await expect(page).toHaveURL(/\/login$/);
});
