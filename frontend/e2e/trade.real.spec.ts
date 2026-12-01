import { test, expect, type APIRequestContext } from '@playwright/test';
import { signIn, expectNoPersistentCredentials } from './auth-fixture';

type RecordIdentity = { id: string; version: string };
type SellingState = { version: string; currentPrice: { retailPrice: string; wholesalePrice: string | null; taxBasis: string } };

async function createRecord(request: APIRequestContext, bearer: string, kind: string, data: Record<string, unknown>): Promise<RecordIdentity> {
  const response = await request.post(`/api/v1/${kind}`, { headers: { Authorization: bearer }, data });
  expect(response.status()).toBe(200);
  const record = (await response.json()).data as RecordIdentity;
  expect(typeof record.id).toBe('string');
  expect(typeof record.version).toBe('string');
  return record;
}

/** Only the disposable CI database is supported. No real-session screenshot, trace or credential attachment. */
test('real trade: exact prices, immutable revisions, stale recovery, barcode lookup and permanent reservation', async ({ page, context }) => {
  test.setTimeout(120_000);
  const username = process.env['ELECTROMART_E2E_USERNAME'];
  const password = process.env['ELECTROMART_E2E_PASSWORD'];
  if (process.env['ELECTROMART_E2E_REAL'] !== '1' || !username || !password) {
    throw new Error('Real trade tests require a disposable CI database and account environment variables.');
  }
  const suffix = Date.now().toString(36).toUpperCase();
  let bearer = '';
  page.on('request', request => {
    if (/^\/api\/v1\/(products|categories|brands|units|tax-rates)(\/|$)/.test(new URL(request.url()).pathname)) {
      bearer = request.headers()['authorization'] ?? bearer;
    }
  });
  await page.goto('/login');
  await signIn(page, username, password);
  await expect(page).toHaveURL(/\/account$/);
  await page.goto('/catalog/products');
  await expect(page.getByRole('heading', { name: 'Products', exact: true })).toBeVisible();
  await expect.poll(() => bearer.length > 0).toBe(true);
  const category = await createRecord(context.request, bearer, 'categories', { name: `Trade lighting ${suffix}` });
  const unit = await createRecord(context.request, bearer, 'units', { code: `TR_${suffix}`, name: `Trade piece ${suffix}`, fractional: false });
  const tax = await createRecord(context.request, bearer, 'tax-rates', { code: `TR_TAX_${suffix}`, rate: '12.3456', effectiveFrom: '2026-01-01', effectiveTo: null });
  const product = await createRecord(context.request, bearer, 'products', { sku: `TR-LED-${suffix}`, name: `Trade bulb ${suffix}`,
    categoryId: category.id, brandId: null, baseUnitId: unit.id, taxRateId: tax.id, hsn: '', warrantyMonths: 0 });
  const pricePath = `/api/v1/products/${product.id}/prices`;
  const barcodePath = `/api/v1/products/${product.id}/barcodes`;
  await page.goto(`/catalog/products/${product.id}/trade`);
  await expect(page.getByRole('heading', { name: 'No selling prices configured', exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Set selling prices', exact: true }).click();
  await page.getByLabel('Retail price (INR)', { exact: true }).fill('999999999999999.9999');
  await page.getByRole('combobox', { name: 'Tax basis', exact: true }).click();
  await page.getByRole('option', { name: 'Tax excluded from these prices', exact: true }).click();
  await page.getByLabel('Reason for change', { exact: true }).fill('CI exact decimal boundary');
  const firstResponse = page.waitForResponse(response => new URL(response.url()).pathname === pricePath && response.request().method() === 'PUT');
  await page.getByRole('button', { name: 'Save prices', exact: true }).click();
  const first = await firstResponse;
  expect(first.status()).toBe(200);
  const firstState = (await first.json()).data as SellingState;
  expect(firstState.currentPrice).toMatchObject({ retailPrice: '999999999999999.9999', wholesalePrice: null, taxBasis: 'EXCLUSIVE' });
  await expect(page.getByRole('dialog')).toBeHidden();
  await expect(page.getByTestId('retail-price')).toHaveText('INR 999999999999999.9999');
  await expect(page.getByTestId('wholesale-price')).toHaveText('Not configured');

  await page.getByRole('button', { name: 'Set selling prices', exact: true }).click();
  await page.getByLabel('Retail price (INR)', { exact: true }).fill('125.3456');
  await page.getByLabel('Reason for change', { exact: true }).fill('Local revision');
  const competing = await context.request.put(pricePath, { headers: { Authorization: bearer, 'If-Match': `"${firstState.version}"` },
    data: { retailPrice: '250.4321', wholesalePrice: '0', taxBasis: 'INCLUSIVE', reason: 'Concurrent CI editor' } });
  expect(competing.status()).toBe(200);
  const competingState = (await competing.json()).data as SellingState;
  const staleResponse = page.waitForResponse(response => new URL(response.url()).pathname === pricePath && response.request().method() === 'PUT');
  await page.getByRole('button', { name: 'Save prices', exact: true }).click();
  expect((await staleResponse).status()).toBe(409);
  await expect(page.getByRole('button', { name: 'Save prices', exact: true })).toBeDisabled();
  await expect(page.getByLabel('Retail price (INR)', { exact: true })).toHaveValue('125.3456');
  await page.getByRole('button', { name: 'Reload latest', exact: true }).click();
  await expect(page.getByLabel('Retail price (INR)', { exact: true })).toHaveValue('250.4321');
  await page.getByLabel('Retail price (INR)', { exact: true }).fill('125.3456');
  await page.getByLabel('Wholesale price (optional, INR)', { exact: true }).fill('110.0000');
  await page.getByLabel('Reason for change', { exact: true }).fill('Reviewed current CI revision');
  const finalResponse = page.waitForResponse(response => new URL(response.url()).pathname === pricePath && response.request().method() === 'PUT');
  await page.getByRole('button', { name: 'Save prices', exact: true }).click();
  const saved = await finalResponse;
  expect(saved.status()).toBe(200);
  expect(saved.request().headers()['if-match']).toBe(`"${competingState.version}"`);
  await expect(page.getByRole('dialog')).toBeHidden();
  await expect(page.getByText('1–3 of 3 revisions', { exact: true })).toBeVisible();
  await expect(page.getByRole('cell', { name: 'CI exact decimal boundary', exact: true })).toBeVisible();

  const code = `000AbC/${suffix}`;
  await page.getByRole('button', { name: 'Assign barcode', exact: true }).click();
  await page.getByLabel('Barcode', { exact: true }).fill(code);
  const assignmentResponse = page.waitForResponse(response => new URL(response.url()).pathname === barcodePath && response.request().method() === 'POST');
  await page.getByRole('dialog').getByRole('button', { name: 'Assign barcode', exact: true }).click();
  const assignment = await assignmentResponse;
  expect(assignment.status()).toBe(200);
  expect((await assignment.json()).data.barcode.barcode).toBe(code);
  await expect(page.getByRole('dialog')).toBeHidden();
  await page.getByRole('link', { name: 'Barcode lookup', exact: true }).click();
  await page.getByLabel('Barcode to look up', { exact: true }).fill(code);
  await page.getByLabel('Barcode to look up', { exact: true }).press('Enter');
  await expect(page.getByTestId('lookup-retail-price')).toHaveText('125.3456');
  await expect(page.getByTestId('lookup-wholesale-price')).toHaveText('110.0000');
  await page.getByRole('link', { name: 'View prices & barcodes', exact: true }).click();
  await page.getByRole('button', { name: `Deactivate barcode ${code}`, exact: true }).click();
  await page.getByLabel('Reason for deactivation', { exact: true }).fill('CI packaging retired');
  await page.getByRole('dialog').getByRole('button', { name: 'Deactivate barcode', exact: true }).click();
  await expect(page.getByRole('dialog')).toBeHidden();
  await expect(page.getByText('Inactive', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Assign barcode', exact: true }).click();
  await page.getByLabel('Barcode', { exact: true }).fill(code);
  const duplicateResponse = page.waitForResponse(response => new URL(response.url()).pathname === barcodePath && response.request().method() === 'POST');
  await page.getByRole('dialog').getByRole('button', { name: 'Assign barcode', exact: true }).click();
  expect((await duplicateResponse).status()).toBe(409);
  await expect(page.getByRole('alert')).toContainText('including inactive codes');
  await page.getByRole('combobox', { name: 'Assignment method', exact: true }).click();
  await page.getByRole('option', { name: 'Generate an internal code', exact: true }).click();
  const generatedResponse = page.waitForResponse(response => new URL(response.url()).pathname === barcodePath && response.request().method() === 'POST');
  await page.getByRole('button', { name: 'Generate and assign', exact: true }).click();
  const generated = await generatedResponse;
  expect(generated.status()).toBe(200);
  expect((await generated.json()).data.barcode.barcode).toMatch(/^EM[A-F0-9]{32}$/);
  await expect(page.getByRole('dialog')).toBeHidden();
  await page.getByRole('link', { name: 'Barcode lookup', exact: true }).click();
  await page.getByLabel('Barcode to look up', { exact: true }).fill(code);
  await page.getByRole('button', { name: 'Look up', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('No matching active barcode');
  await expectNoPersistentCredentials(page);
  await page.getByRole('link', { name: 'My account', exact: true }).click();
  await page.getByRole('button', { name: 'Sign out', exact: true }).click();
  await expect(page).toHaveURL(/\/login$/);
});
