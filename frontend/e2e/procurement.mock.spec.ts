import { test, expect } from '@playwright/test';
import { installProcurementFixture } from './procurement-fixture';
import { expectNoPageOverflow } from './catalog-fixture';

test('procurement: create supplier and receive verified base-unit goods once', async ({ page, context }) => {
  const fixture=await installProcurementFixture(context);
  await page.goto('/suppliers');
  await page.getByRole('button',{name:'Add supplier'}).click();
  await page.getByRole('textbox',{name:'Supplier name'}).fill('Electrical wholesaler');
  await page.getByRole('textbox',{name:'Phone (optional)'}).fill('+91 99887 76655');
  await page.getByRole('textbox',{name:'GSTIN (optional)'}).fill('27aaaaa0000a1z5');
  await page.getByRole('button',{name:'Save supplier'}).click();
  await expect(page.getByText('Electrical wholesaler',{exact:true})).toBeVisible();
  expect(fixture.suppliers.some(s=>s.gstin==='27AAAAA0000A1Z5')).toBe(true);

  await page.goto('/purchases/receipts');
  await expect(page.getByRole('heading',{name:'Receive goods'})).toBeVisible();
  await page.getByRole('button',{name:/Electrical wholesaler/}).click();
  await page.getByRole('textbox',{name:'Supplier invoice / delivery reference'}).fill('DELIVERY-001');
  await page.getByRole('button',{name:'Add Copper wire'}).click();
  await page.getByRole('textbox',{name:'Quantity for Copper wire'}).fill('2.5');
  await page.getByRole('textbox',{name:'Unit cost for Copper wire'}).fill('75.0000');
  await page.getByRole('checkbox',{name:/I verified the physical goods/}).check();
  await page.getByRole('button',{name:'Receive goods and increase stock'}).click();
  await expect(page.getByRole('heading',{name:'Receipt DELIVERY-001'})).toBeVisible();
  await expect(page.getByRole('region',{name:'Posted receipt lines'})
    .getByText('187.5000',{exact:true})).toBeVisible();
  expect(fixture.writes).toHaveLength(1);
  expect(fixture.writes[0].body['items']).toEqual([
    {productId:'77',quantity:'2.5',unitCost:'75.0000'},
  ]);
  expect(fixture.writes[0].key).toMatch(/^[a-f0-9-]{36}$/);
  expect(fixture.writes[0].bearer).toContain('Bearer');
  expect(fixture.receipts).toHaveLength(1);
  await expectNoPageOverflow(page);
});

test('procurement: unknown receipt posting blocks duplicate, filters history and requires explicit review', async ({ page, context }) => {
  const fixture=await installProcurementFixture(context);
  await page.goto('/purchases/receipts');
  await page.getByRole('button',{name:/Supplier Fixture/}).click();
  await page.getByRole('textbox',{name:'Supplier invoice / delivery reference'}).fill('UNCONFIRMED-ONE');
  await page.getByRole('button',{name:'Add Copper wire'}).click();
  await page.getByRole('textbox',{name:'Quantity for Copper wire'}).fill('1');
  await page.getByRole('textbox',{name:'Unit cost for Copper wire'}).fill('0');
  await page.getByRole('checkbox',{name:/I verified the physical goods/}).check();
  fixture.failNextReceipt();
  await page.getByRole('button',{name:'Receive goods and increase stock'}).click();
  await expect(page.getByText('Posting result not confirmed.')).toBeVisible();
  await expect(page.getByRole('button',{name:'Receive goods and increase stock'})).toBeDisabled();
  await expect(page.getByRole('region',{name:'Received goods table'}).getByText('UNCONFIRMED-ONE')).toBeVisible();
  await page.getByRole('button',{name:'View lines'}).click();
  await expect(page.getByRole('heading',{name:'Receipt UNCONFIRMED-ONE'})).toBeVisible();
  await page.getByRole('button',{name:'I checked existing receipts'}).click();
  expect(fixture.writes).toHaveLength(1);
});

test('procurement: cashier cannot open supplier or receipt routes', async ({ page, context }) => {
  await installProcurementFixture(context,{cashier:true});
  await page.goto('/suppliers');
  await expect(page).toHaveURL(/\/account$/);
  await page.goto('/purchases/receipts');
  await expect(page).toHaveURL(/\/account$/);
  await expect(page.getByRole('button',{name:'Add supplier'})).toHaveCount(0);
});
