import { mkdir } from 'node:fs/promises';
import { join } from 'node:path';
import { test, expect, type Page } from '@playwright/test';
import { expectNoPersistentCredentials } from './auth-fixture';
import { expectNoPageOverflow } from './catalog-fixture';
import { installTradeFixture } from './trade-fixture';

async function setTaxBasis(page: Page, label = 'Tax excluded from these prices') {
  await page.getByRole('combobox', { name: 'Tax basis', exact: true }).click();
  await page.getByRole('option', { name: label, exact: true }).click();
}

async function settledDialog(page: Page) {
  await expect(page.getByRole('dialog')).toBeVisible();
  await expect.poll(() => page.getByRole('dialog').evaluate(element => element.getAnimations({ subtree: true })
    .filter(animation => animation.playState === 'running').length)).toBe(0);
}

test('prices: unset is explicit, tax basis required, exact values and nullable wholesale persist in history', async ({ page, context }) => {
  const fixture = await installTradeFixture(context);
  await page.goto('/catalog/products');
  await page.getByRole('link', { name: 'Prices & barcodes for LED bulb', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'No selling prices configured', exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Set selling prices', exact: true }).click();
  await page.getByLabel('Retail price (INR)', { exact: true }).fill('999999999999999.9999');
  await page.getByLabel('Reason for change', { exact: true }).fill('Initial retail price');
  await page.getByRole('button', { name: 'Save prices', exact: true }).click();
  await expect(page.getByText('Choose whether tax is included or excluded.', { exact: true })).toBeVisible();
  expect(fixture.writes).toHaveLength(0);
  await setTaxBasis(page);
  await page.getByRole('button', { name: 'Save prices', exact: true }).click();
  await expect(page.getByRole('dialog')).toBeHidden();
  await expect(page.getByTestId('retail-price')).toHaveText('INR 999999999999999.9999');
  await expect(page.getByTestId('wholesale-price')).toHaveText('Not configured');
  expect(fixture.writes[0].body).toEqual({ retailPrice: '999999999999999.9999', wholesalePrice: null,
    taxBasis: 'EXCLUSIVE', reason: 'Initial retail price' });
  expect(fixture.writes[0].ifMatch).toBe('"0"');
  await expect(page.getByRole('cell', { name: 'Initial retail price', exact: true })).toBeVisible();

  await page.getByRole('button', { name: 'Set selling prices', exact: true }).click();
  await page.getByLabel('Wholesale price (optional, INR)', { exact: true }).fill('0');
  await page.getByLabel('Reason for change', { exact: true }).fill('Explicit zero wholesale');
  await page.getByRole('button', { name: 'Save prices', exact: true }).click();
  await expect(page.getByRole('dialog')).toBeHidden();
  await expect(page.getByTestId('wholesale-price')).toHaveText('INR 0.0000');
  expect(fixture.prices).toHaveLength(2);
  await expectNoPersistentCredentials(page);
});

test('stale price writes require explicit reload and preserve entered values until then', async ({ page, context }) => {
  const fixture = await installTradeFixture(context);
  fixture.seedPrices();
  await page.goto('/catalog/products/1/trade');
  await page.getByRole('button', { name: 'Set selling prices', exact: true }).click();
  await page.getByLabel('Retail price (INR)', { exact: true }).fill('321.1234');
  await page.getByLabel('Reason for change', { exact: true }).fill('Local revision');
  fixture.conflictNextWrite();
  await page.getByRole('button', { name: 'Save prices', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('Someone updated this product');
  await expect(page.getByLabel('Retail price (INR)', { exact: true })).toHaveValue('321.1234');
  await expect(page.getByRole('button', { name: 'Save prices', exact: true })).toBeDisabled();
  expect(fixture.writes).toHaveLength(1);
  await page.getByRole('button', { name: 'Reload latest', exact: true }).click();
  await expect(page.getByLabel('Retail price (INR)', { exact: true })).toHaveValue('250.4321');
  await page.getByLabel('Retail price (INR)', { exact: true }).fill('321.1234');
  await page.getByLabel('Reason for change', { exact: true }).fill('Reviewed current revision');
  await page.getByRole('button', { name: 'Save prices', exact: true }).click();
  await expect(page.getByRole('dialog')).toBeHidden();
  await expect(page.getByTestId('retail-price')).toHaveText('INR 321.1234');
  expect(fixture.writes[1].ifMatch).toBe('"2"');
});

test('an unconfirmed write is never replayed and requires checking saved state', async ({ page, context }) => {
  const fixture = await installTradeFixture(context);
  await page.goto('/catalog/products/1/trade');
  await page.getByRole('button', { name: 'Assign barcode', exact: true }).click();
  await page.getByLabel('Barcode', { exact: true }).fill('000Uncertain/1');
  fixture.makeNextWriteUnconfirmed();
  await page.getByRole('dialog').getByRole('button', { name: 'Assign barcode', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('result could not be confirmed');
  await expect(page.getByRole('dialog').getByRole('button', { name: 'Assign barcode', exact: true })).toBeDisabled();
  expect(fixture.writes).toHaveLength(1);
  await page.getByRole('button', { name: 'Close and check latest', exact: true }).click();
  await expect(page.getByRole('dialog')).toBeHidden();
  await expect(page.getByText('000Uncertain/1', { exact: true })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Assign barcode', exact: true })).toBeDisabled();
  await page.getByRole('button', { name: 'I have checked the latest barcodes', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Assign barcode', exact: true })).toBeEnabled();
  expect(fixture.writes).toHaveLength(1);
});

test('lost generated-code response resets the inactive filter and blocks another write until fresh results are reviewed', async ({ page, context }) => {
  const fixture = await installTradeFixture(context);
  await page.goto('/catalog/products/1/trade');
  await page.getByRole('combobox', { name: 'Barcode status', exact: true }).click();
  await page.getByRole('option', { name: 'Inactive', exact: true }).click();
  await page.getByRole('button', { name: 'Assign barcode', exact: true }).click();
  await page.getByRole('combobox', { name: 'Assignment method', exact: true }).click();
  await page.getByRole('option', { name: 'Generate an internal code', exact: true }).click();
  fixture.makeNextWriteUnconfirmed();
  await page.getByRole('button', { name: 'Generate and assign', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('result could not be confirmed');
  fixture.failBarcodeReads(true);
  await page.getByRole('button', { name: 'Close and check latest', exact: true }).click();
  await expect(page.getByRole('dialog')).toBeHidden();
  await expect(page.getByRole('combobox', { name: 'Barcode status', exact: true })).toContainText('All');
  await expect(page.getByRole('alert')).toContainText('temporarily unavailable');
  await expect(page.getByRole('button', { name: 'Assign barcode', exact: true })).toBeDisabled();
  await expect(page.getByRole('button', { name: 'I have checked the latest barcodes', exact: true })).toBeDisabled();
  fixture.failBarcodeReads(false);
  await page.getByRole('button', { name: 'Try again', exact: true }).click();
  await expect(page.getByText(fixture.barcodes[0].barcode, { exact: true })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Assign barcode', exact: true })).toBeDisabled();
  await page.getByRole('button', { name: 'I have checked the latest barcodes', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Assign barcode', exact: true })).toBeEnabled();
  expect(fixture.writes).toHaveLength(1);
});

test('barcode assignment preserves exact codes, generation is explicit, and inactive codes stay reserved', async ({ page, context }) => {
  const fixture = await installTradeFixture(context);
  fixture.seedPrices();
  await page.goto('/catalog/products/1/trade');
  await page.getByRole('button', { name: 'Assign barcode', exact: true }).click();
  await page.getByLabel('Barcode', { exact: true }).fill('000aBc/23');
  await page.getByRole('dialog').getByRole('button', { name: 'Assign barcode', exact: true }).click();
  await expect(page.getByRole('dialog')).toBeHidden();
  await expect(page.getByText('000aBc/23', { exact: true })).toBeVisible();
  expect(fixture.writes[0].body).toEqual({ mode: 'MANUAL', barcode: '000aBc/23' });
  await page.getByRole('link', { name: 'Barcode lookup', exact: true }).click();
  await page.getByLabel('Barcode to look up', { exact: true }).fill('000aBc/23');
  await page.getByLabel('Barcode to look up', { exact: true }).press('Enter');
  await expect(page.getByRole('heading', { name: 'LED bulb', exact: true })).toBeVisible();
  await expect(page.getByTestId('lookup-retail-price')).toHaveText('125.3456');
  await page.getByRole('link', { name: 'View prices & barcodes', exact: true }).click();
  await page.getByRole('button', { name: 'Deactivate barcode 000aBc/23', exact: true }).click();
  await page.getByLabel('Reason for deactivation', { exact: true }).fill('Packaging retired');
  await page.getByRole('dialog').getByRole('button', { name: 'Deactivate barcode', exact: true }).click();
  await expect(page.getByRole('dialog')).toBeHidden();
  await expect(page.getByText('Inactive', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Assign barcode', exact: true }).click();
  await page.getByLabel('Barcode', { exact: true }).fill('000aBc/23');
  await page.getByRole('dialog').getByRole('button', { name: 'Assign barcode', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('including inactive codes');
  await page.getByRole('combobox', { name: 'Assignment method', exact: true }).click();
  await page.getByRole('option', { name: 'Generate an internal code', exact: true }).click();
  await page.getByRole('button', { name: 'Generate and assign', exact: true }).click();
  await expect(page.getByRole('dialog')).toBeHidden();
  expect(fixture.barcodes[0].barcode).toMatch(/^EM[A-F0-9]{32}$/);
  expect(fixture.writes.at(-1)?.body).toEqual({ mode: 'GENERATE', barcode: null });
  await page.getByRole('link', { name: 'Barcode lookup', exact: true }).click();
  await page.getByLabel('Barcode to look up', { exact: true }).fill('000aBc/23');
  await page.getByRole('button', { name: 'Look up', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('No matching active barcode');
});

test('cashier sees active current prices and barcode lookup without history or write controls', async ({ page, context }) => {
  const fixture = await installTradeFixture(context, { cashier: true });
  fixture.seedPrices('199.0000', null, 'INCLUSIVE');
  fixture.seedBarcode();
  const inactive = fixture.seedBarcode('OLD-CODE');
  inactive.active = false;
  inactive.deactivatedAt = '2026-12-01T13:00:00Z';
  await page.goto('/catalog/products/1/trade');
  await expect(page.getByTestId('retail-price')).toHaveText('INR 199.0000');
  await expect(page.getByRole('button', { name: 'Set selling prices', exact: true })).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Assign barcode', exact: true })).toHaveCount(0);
  await expect(page.getByRole('heading', { name: 'Price history', exact: true })).toHaveCount(0);
  await expect(page.getByText('OLD-CODE', { exact: true })).toHaveCount(0);
  expect(fixture.reads.some(path => path.endsWith('/history'))).toBe(false);
  await page.getByRole('link', { name: 'Barcode lookup', exact: true }).click();
  await page.getByLabel('Barcode to look up', { exact: true }).fill('000AbC-LED/23');
  await page.getByRole('button', { name: 'Look up', exact: true }).click();
  await expect(page.getByTestId('lookup-wholesale-price')).toHaveText('Not configured');
  await expectNoPersistentCredentials(page);
});

test('history and barcode lists paginate without exposing a previous page after navigation', async ({ page, context }) => {
  const fixture = await installTradeFixture(context);
  for (let i = 0; i < 22; i++) {
    fixture.seedPrices(`${100 + i}`, null, 'EXCLUSIVE', `Revision ${i + 1}`);
    fixture.seedBarcode(`000-PAGE-${i + 1}`);
  }
  await page.goto('/catalog/products/1/trade');
  await expect(page.getByText('1–20 of 22 revisions', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Next history page', exact: true }).click();
  await expect(page.getByText('21–22 of 22 revisions', { exact: true })).toBeVisible();
  await expect(page.getByRole('cell', { name: 'Revision 1', exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Next barcode page', exact: true }).click();
  await expect(page.getByText('21–22 of 22 barcodes', { exact: true })).toBeVisible();
  await page.goto('/catalog/products/999/trade');
  await expect(page.getByRole('alert')).toContainText('No matching active barcode or available product');
  await expect(page.getByText('000-PAGE-1', { exact: true })).toHaveCount(0);
});

test('trade fixture visuals are settled and usable on desktop and mobile', async ({ page, context }) => {
  test.setTimeout(60_000);
  const fixture = await installTradeFixture(context);
  fixture.seedPrices('125.3456', '110.0000', 'INCLUSIVE', 'Opening catalogue prices');
  fixture.seedBarcode('000AbC-LED/23');
  fixture.seedBarcode('EM0123456789ABCDEF0123456789ABCDEF', true);
  const directory = process.env['ELECTROMART_VISUAL_DIR'];
  if (directory) await mkdir(directory, { recursive: true });
  for (const viewport of [{ name: 'desktop', width: 1440, height: 1000 }, { name: 'mobile', width: 390, height: 844 }]) {
    await page.setViewportSize(viewport);
    await page.goto('/catalog/products/1/trade');
    await expect(page.getByRole('cell', { name: 'Opening catalogue prices', exact: true })).toBeVisible();
    await expectNoPageOverflow(page);
    if (directory) await page.screenshot({ path: join(directory, `trade-${viewport.name}.png`), fullPage: true, animations: 'disabled' });
    await page.getByRole('button', { name: 'Set selling prices', exact: true }).click();
    await settledDialog(page);
    await expectNoPageOverflow(page);
    if (directory) await page.screenshot({ path: join(directory, `trade-price-dialog-${viewport.name}.png`), fullPage: true, animations: 'disabled' });
    await page.getByRole('button', { name: 'Cancel', exact: true }).click();
    await expect(page.getByRole('dialog')).toBeHidden();
  }
  await page.getByRole('link', { name: 'Barcode lookup', exact: true }).click();
  await page.getByLabel('Barcode to look up', { exact: true }).fill('000AbC-LED/23');
  await page.getByRole('button', { name: 'Look up', exact: true }).click();
  await expect(page.getByTestId('lookup-retail-price')).toHaveText('125.3456');
  await expectNoPageOverflow(page);
  if (directory) await page.screenshot({ path: join(directory, 'trade-lookup-mobile.png'), fullPage: true, animations: 'disabled' });
});
