import { test, expect, type APIRequestContext } from '@playwright/test';
import { signIn, expectNoPersistentCredentials } from './auth-fixture';

async function create(request:APIRequestContext,bearer:string,kind:string,
  data:Record<string,unknown>):Promise<{id:string;version:string}> {
  const response=await request.post('/api/v1/'+kind,{headers:{Authorization:bearer},data});
  expect(response.status()).toBe(200);
  const value=(await response.json()).data as {id:string;version:string};
  expect(typeof value.id).toBe('string');
  return value;
}

/** Disposable GitHub CI MySQL only. Never use live shop credentials or logs in artifacts. */
test('real receiving: supplier UI + posted goods increase the right product stock once',async({page,context})=>{
  test.setTimeout(120_000);
  const username=process.env['ELECTROMART_E2E_USERNAME'];
  const password=process.env['ELECTROMART_E2E_PASSWORD'];
  if(process.env['ELECTROMART_E2E_REAL']!=='1'||!username||!password)
    throw new Error('Real procurement E2E requires isolated fixture environment.');
  let bearer='';
  page.on('request',r=>{
    if(new URL(r.url()).pathname==='/api/v1/products'&&r.method()==='GET')
      bearer=r.headers()['authorization']??bearer;
  });
  await page.goto('/login');
  await signIn(page,username,password);
  await page.goto('/catalog/products');
  await expect(page.getByRole('heading',{name:'Products',exact:true})).toBeVisible();
  await expect.poll(()=>bearer.length>0).toBe(true);
  const suffix=Date.now().toString(36).toUpperCase();
  const category=await create(context.request,bearer,'categories',{name:'Receiving '+suffix});
  const unit=await create(context.request,bearer,'units',{code:'RCV_'+suffix,name:'Received metre '+suffix,fractional:true});
  const tax=await create(context.request,bearer,'tax-rates',{code:'RV_'+suffix,rate:'0',
    effectiveFrom:'2026-01-01',effectiveTo:null});
  const product=await create(context.request,bearer,'products',{
    sku:'RCV-'+suffix,name:'Received cable '+suffix,categoryId:category.id,
    brandId:null,baseUnitId:unit.id,taxRateId:tax.id,hsn:'',warrantyMonths:0,
  });

  await page.goto('/suppliers');
  await page.getByRole('button',{name:'Add supplier'}).click();
  await page.getByRole('textbox',{name:'Supplier name'}).fill('Receiving vendor '+suffix);
  await page.getByRole('button',{name:'Save supplier'}).click();
  await expect(page.getByText('Receiving vendor '+suffix,{exact:true})).toBeVisible();

  await page.goto('/purchases/receipts');
  await page.getByRole('textbox',{name:'Search supplier by name or GSTIN'}).fill('Receiving vendor '+suffix);
  await page.getByRole('button',{name:'Find'}).first().click();
  await page.getByRole('button',{name:new RegExp('Receiving vendor '+suffix)}).click();
  const document='DOC-'+suffix;
  await page.getByRole('textbox',{name:'Supplier invoice / delivery reference'}).fill(document);
  await page.getByRole('textbox',{name:'Search product name or SKU'}).fill('RCV-'+suffix);
  await page.getByRole('button',{name:'Find'}).last().click();
  await page.getByRole('button',{name:'Add Received cable '+suffix}).click();
  await page.getByRole('textbox',{name:'Quantity for Received cable '+suffix}).fill('2.5');
  await page.getByRole('textbox',{name:'Unit cost for Received cable '+suffix}).fill('10.5000');
  await page.getByRole('checkbox',{name:/I verified the physical goods/}).check();
  const capture=page.waitForResponse(r=>new URL(r.url()).pathname==='/api/v1/purchases/receipts'
    && r.request().method()==='POST');
  await page.getByRole('button',{name:'Receive goods and increase stock'}).click();
  const response=await capture;
  expect(response.status()).toBe(200);
  expect((await response.json()).data.summary.totalCost).toBe('26.2500');
  await expect(page.getByRole('heading',{name:'Receipt '+document})).toBeVisible();

  const balances=await context.request.get('/api/v1/inventory/balances',
    {headers:{Authorization:bearer}});
  expect(balances.status()).toBe(200);
  const rows=(await balances.json()).data.items as {
    productId:string;quantity:string;recorded:boolean;counted:boolean;version:string
  }[];
  const onHand=rows.find(x=>x.productId===product.id);
  expect(onHand).toMatchObject({quantity:'2.500000',recorded:true,counted:false,version:'1'});
  const moves=await context.request.get('/api/v1/inventory/movements?productId='+product.id,
    {headers:{Authorization:bearer}});
  expect(moves.status()).toBe(200);
  expect((await moves.json()).data.items[0].sourceType).toBe('GOODS_RECEIPT');
  const supplierId=(await response.json()).data.summary.supplierId as string;
  const duplicate=await context.request.post('/api/v1/purchases/receipts',{
    headers:{Authorization:bearer,'Idempotency-Key':crypto.randomUUID()},
    data:{supplierId,documentReference:document,documentDate:'2026-12-01',
      items:[{productId:product.id,quantity:'2.5',unitCost:'10.5000'}]},
  });
  expect(duplicate.status()).toBe(409);
  await expectNoPersistentCredentials(page);
});
