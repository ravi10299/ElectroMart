import { test, expect, type BrowserContext, type Route } from '@playwright/test';
import { installAuthFixture } from './auth-fixture';
import { expectNoPageOverflow } from './catalog-fixture';

type Row={id:string;version:string;name:string;phone:string|null;gstin:string|null;address:string|null;active:boolean};
async function fixture(context: BrowserContext, cashier=false) {
  const auth=await installAuthFixture(context,{role:cashier?'CASHIER':'ADMIN',
    permissions:cashier?['products:read']:['suppliers:read','suppliers:write']});
  await auth.seedSession();
  const rows:Row[]=[{id:'1',version:'0',name:'Fixture Distributor',
    phone:'+91 90000 00000',gstin:null,address:'Varanasi',active:true}];
  let nextId=1;
  let conflictNext=false;
  let uncertainNext=false;
  const writes:{method:string;body:Record<string,unknown>;ifMatch:string|undefined}[]=[];
  const send=(route:Route,status:number,data:unknown,code?:string)=>route.fulfill({
    status,contentType:'application/json',
    body:JSON.stringify(code?{success:false,code,message:'Fixture error',errors:[],correlationId:'fixture'}:
      {success:true,data,message:'Fixture suppliers',timestamp:new Date().toISOString()}),
  });
  await context.route('**/api/v1/suppliers**',async route=>{
    const req=route.request();
    const url=new URL(req.url()),parts=url.pathname.split('/').filter(Boolean),id=parts[3];
    const deact=parts[4]==='deactivate', method=req.method();
    const headers=await req.allHeaders();
    if(!headers['authorization']?.startsWith('Bearer '))return send(route,401,null,'UNAUTHENTICATED');
    if(cashier)return send(route,403,null,'FORBIDDEN');
    if(method==='GET'&&!id){
      const search=(url.searchParams.get('search')??'').toLowerCase();
      const active=url.searchParams.get('active');
      const filtered=rows.filter(row=>(active===null||String(row.active)===active)
        && (row.name+' '+row.phone+' '+row.gstin).toLowerCase().includes(search))
        .sort((a,b)=>Number(b.id)-Number(a.id));
      const page=Number(url.searchParams.get('page')??0);
      const size=Number(url.searchParams.get('size')??20);
      return send(route,200,{items:filtered.slice(page*size,page*size+size),page,size,totalElements:filtered.length});
    }
    const row=rows.find(row=>row.id===id);
    if(id&&!row)return send(route,404,null,'NOT_FOUND');
    if(method==='GET'&&row)return send(route,200,{...row});
    const body=(req.postDataJSON()??{}) as Record<string,unknown>;
    writes.push({method,body,ifMatch:headers['if-match']});
    if(row){
      if(conflictNext){
        conflictNext=false;
        row.version=(BigInt(row.version)+1n).toString();
        row.name='Updated by another session';
      }
      if(headers['if-match']!==`"${row.version}"`)return send(route,409,null,'VERSION_CONFLICT');
      if(!row.active)return send(route,409,null,'RESOURCE_INACTIVE');
      if(deact){row.active=false;}
      else Object.assign(row,body);
      row.version=(BigInt(row.version)+1n).toString();
      return send(route,200,{...row});
    }
    if(rows.some(row=>row.name.toLowerCase()===String(body['name']).toLowerCase()||
      (body['gstin']&&row.gstin===body['gstin'])))return send(route,409,null,'DUPLICATE_SUPPLIER');
    const created:Row={...body,id:String(++nextId),version:'0',active:true} as Row;
    rows.push(created);
    if(uncertainNext){uncertainNext=false;return route.abort('failed');}
    return send(route,200,{...created});
  });
  return {rows,writes,conflict:()=>{conflictNext=true;},uncertain:()=>{uncertainNext=true;}};
}

test('supplier directory: create, search, edit, conflict reload, deactivate',async({page,context})=>{
  const state=await fixture(context);
  await page.goto('/suppliers');
  await expect(page.getByRole('heading',{name:'Suppliers'})).toBeVisible();
  await page.getByRole('button',{name:'Add supplier',exact:true}).first().click();
  await page.getByLabel('Supplier name').fill('New Electrical Distributor');
  await page.getByLabel('Phone (optional)').fill('+91 98888 77777');
  await page.getByLabel('GSTIN (optional)').fill('09abcde1234f1z2');
  await page.getByLabel('Address (optional)').fill('Varanasi');
  await page.getByRole('button',{name:'Create supplier'}).click();
  await expect(page.getByRole('dialog')).toBeHidden();
  await page.getByLabel('Search supplier').fill('New Electrical');
  await page.getByRole('button',{name:'Search',exact:true}).click();
  await expect(page.getByText('New Electrical Distributor',{exact:true})).toBeVisible();
  expect(state.writes[0].body).toEqual({name:'New Electrical Distributor',phone:'+91 98888 77777',
    gstin:'09ABCDE1234F1Z2',address:'Varanasi'});
  expect(Object.keys(state.writes[0].body)).not.toContain('shopId');
  await page.getByRole('button',{name:'Edit New Electrical Distributor'}).click();
  await page.getByLabel('Supplier name').fill('Unsaved name');
  state.conflict();
  await page.getByRole('button',{name:'Save changes'}).click();
  await expect(page.getByRole('alert')).toContainText('Someone updated this supplier');
  await expect(page.getByRole('button',{name:'Save changes'})).toBeDisabled();
  await page.getByRole('button',{name:'Reload latest'}).click();
  await expect(page.getByLabel('Supplier name')).toHaveValue('Updated by another session');
  await page.getByLabel('Supplier name').fill('Reviewed distributor');
  await page.getByRole('button',{name:'Save changes'}).click();
  await expect(page.getByRole('dialog')).toBeHidden();
  await page.getByLabel('Search supplier').fill('Reviewed');
  await page.getByRole('button',{name:'Search',exact:true}).click();
  await expect(page.getByText('Reviewed distributor',{exact:true})).toBeVisible();
  await page.getByRole('button',{name:'Deactivate Reviewed distributor'}).click();
  await page.getByRole('dialog').getByRole('button',{name:'Deactivate',exact:true}).click();
  await expect(page.getByRole('row').filter({hasText:'Reviewed distributor'}).getByText('Inactive',{exact:true})).toBeVisible();
  expect(state.writes.filter(x=>x.method==='POST'&&Object.keys(x.body).length>0)).toHaveLength(1);
  expect(state.writes.filter(x=>x.method==='PUT').map(x=>x.ifMatch)).toEqual(['"0"','"1"']);
});

test('supplier directory: lost create response is reviewed not automatically retried',async({page,context})=>{
  const state=await fixture(context);
  state.uncertain();
  await page.goto('/suppliers');
  await page.getByRole('button',{name:'Add supplier',exact:true}).first().click();
  await page.getByLabel('Supplier name').fill('Unconfirmed supplier');
  await page.getByRole('button',{name:'Create supplier'}).click();
  await expect(page.getByRole('alert')).toContainText('result may have been saved');
  await expect(page.getByRole('button',{name:'Create supplier'})).toBeDisabled();
  await page.getByRole('button',{name:'Close and check suppliers'}).click();
  await expect(page.getByText('Unconfirmed supplier',{exact:true})).toBeVisible();
  expect(state.writes).toHaveLength(1);
});

test('supplier directory: denied to cashier and responsive on desktop/mobile',async({page,context})=>{
  await fixture(context,true);
  await page.goto('/suppliers');
  await expect(page).toHaveURL(/\/account$/);
  await expect(page.getByRole('heading',{name:'Suppliers'})).toHaveCount(0);
});
test('supplier directory: responsive layouts avoid viewport overflow',async({page,context})=>{
  await fixture(context);
  for(const dimensions of [{width:1440,height:900},{width:390,height:844}]){
    await page.setViewportSize(dimensions);
    await page.goto('/suppliers');
    await expect(page.getByRole('heading',{name:'Suppliers'})).toBeVisible();
    await expectNoPageOverflow(page);
    await page.getByRole('button',{name:'Add supplier',exact:true}).first().click();
    await expect(page.getByRole('dialog')).toBeVisible();
    await expectNoPageOverflow(page);
    await page.getByRole('button',{name:'Cancel',exact:true}).click();
  }
});
