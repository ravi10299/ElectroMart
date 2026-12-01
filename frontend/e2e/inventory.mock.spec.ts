import { test, expect } from '@playwright/test';
import { installAuthFixture } from './auth-fixture';
import { expectNoPageOverflow } from './catalog-fixture';

test('inventory: opening count, adjustment history and reload preserve confirmed quantity', async ({ page, context }) => {
  const auth = await installAuthFixture(context, { role: 'ADMIN',
    permissions: ['inventory:read', 'inventory:adjust', 'products:read'] });
  await auth.seedSession();

  let quantity = '0.000000';
  let version = '0';
  let counted = false;
  let nextId = 1;
  let failNext = false;
  const writes: { key: string; version: string }[] = [];
  const movements: Record<string, unknown>[] = [];
  const response = (status: number, data: unknown, code?: string) => ({
    status, contentType: 'application/json',
    body: JSON.stringify(code
      ? { success: false, code, message: 'Fixture inventory rejection.', errors: [], correlationId: 'fixture' }
      : { success: true, data, message: 'Fixture inventory response.', timestamp: new Date().toISOString() }),
  });

  await context.route('**/api/v1/inventory/**', async route => {
    const req = route.request();
    const path = new URL(req.url()).pathname;
    const url = new URL(req.url());
    const headers = await req.allHeaders();
    if (!headers['authorization']?.startsWith('Bearer ')) {
      return route.fulfill(response(401, null, 'UNAUTHENTICATED'));
    }
    const pageIndex = Number(url.searchParams.get('page') ?? 0);
    if (path.endsWith('/balances')) {
      const rows = [{ productId: '1', sku: 'LED-TEST', name: 'LED bulb', unitCode: 'PCS',
        fractional: false, active: true, recorded: counted, counted, quantity, version }];
      const matches = rows.filter(row => row.sku.toLowerCase().includes((url.searchParams.get('search') ?? '').toLowerCase())
        || row.name.toLowerCase().includes((url.searchParams.get('search') ?? '').toLowerCase()));
      return route.fulfill(response(200, { items: matches.slice(pageIndex*20,pageIndex*20+20),
        totalElements: matches.length, page: pageIndex, size: 20 }));
    }
    if (path.endsWith('/movements')) return route.fulfill(response(200, {
      items: movements.slice(pageIndex*20,pageIndex*20+20), totalElements: movements.length,
      page: pageIndex, size: 20,
    }));
    if (path.endsWith('/adjustments')) {
      const body = req.postDataJSON() as Record<string,string>;
      writes.push({ key: headers['idempotency-key'], version: headers['if-match'] });
      if (headers['if-match'] !== `"${version}"`) {
        return route.fulfill(response(409, null, 'VERSION_CONFLICT'));
      }
      const before = quantity;
      const delta = (Number(body['countedQuantity']) - Number(before)).toFixed(6);
      counted = true;
      quantity = Number(body['countedQuantity']).toFixed(6);
      version = (BigInt(version) + 1n).toString();
      const id = String(nextId++);
      if (delta !== '0.000000') movements.unshift({
        id, adjustmentId: id, receiptLineId: null, sourceType: 'PHYSICAL_COUNT', productId: '1', delta, balanceAfter: quantity,
        occurredAt: '2026-12-01T12:00:00Z', reason: body['reason'],
      });
      if (failNext) { failNext = false; return route.abort('failed'); }
      return route.fulfill(response(200, { adjustmentId: id, productId: '1', beforeQuantity: before,
        afterQuantity: quantity, delta, balanceVersion: version, postedAt: '2026-12-01T12:00:00Z',
        replayed: false }));
    }
    return route.fulfill(response(404,null,'NOT_FOUND'));
  });

  await page.goto('/inventory');
  await expect(page.getByText('No stock recorded', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'View / count' }).click();
  await page.getByRole('textbox', { name: 'Counted quantity (PCS)' }).fill('12');
  await page.getByRole('textbox', { name: 'Reason for count' }).fill('Opening stock');
  await page.getByRole('button', { name: 'Post count' }).click();
  await expect(page.getByText('12.000000', { exact: true })).toBeVisible();
  expect(writes).toHaveLength(1);
  expect(writes[0].version).toBe('"0"');
  expect(writes[0].key).toMatch(/^[a-f0-9-]{36}$/);
  await page.getByRole('button', { name: 'View / count' }).click();
  await expect(page.getByText('12.000000', { exact: true })).toBeVisible();
  await expect(page.getByText('Opening stock', { exact: true })).toBeVisible();
  await page.getByRole('textbox', { name: 'Counted quantity (PCS)' }).fill('11');
  await page.getByRole('textbox', { name: 'Reason for count' }).fill('Physical recount');
  failNext = true;
  await page.getByRole('button', { name: 'Post count' }).click();
  await expect(page.getByText('Count result needs checking.')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Post count' })).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'I have checked both' })).toBeEnabled();
  await page.getByRole('button', { name: 'I have checked both' }).click();
  await expect(page.getByRole('region', { name: 'Stock balance table' }).getByText('11.000000', { exact: true })).toBeVisible();
  await expectNoPageOverflow(page);
  expect(writes).toHaveLength(2);
});
