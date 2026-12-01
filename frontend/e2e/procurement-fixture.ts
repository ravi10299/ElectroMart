import { type BrowserContext, type Route } from '@playwright/test';
import { installAuthFixture } from './auth-fixture';

interface Supplier {
  id:string;name:string;phone:string|null;gstin:string|null;address:string|null;active:boolean;version:string;
}
interface ReceiptSummary {
  id:string;supplierId:string;supplierName:string;documentReference:string;
  documentDate:string;totalCost:string;lineCount:number;postedAt:string;
}
interface Receipt {summary:ReceiptSummary;items:Record<string,unknown>[];replayed:boolean;}

export async function installProcurementFixture(context:BrowserContext,options:{cashier?:boolean}={}) {
  const auth=await installAuthFixture(context,{role:options.cashier?'CASHIER':'ADMIN',
    permissions:options.cashier?['inventory:read','products:read']
      :['inventory:read','inventory:adjust','products:read','suppliers:read','suppliers:write',
        'purchases:read','purchases:post','costs:read'],
  });
  await auth.seedSession();
  const suppliers:Supplier[]=[
    {id:'1',name:'Supplier Fixture',phone:null,gstin:null,address:null,active:true,version:'0'},
  ];
  const receipts:Receipt[]=[];
  const writes:{body:Record<string,unknown>;key:string|undefined;bearer:string|undefined}[]=[];
  let failedNext=false;
  let next=2;
  const reply=(route:Route,status:number,data:unknown,code?:string)=>route.fulfill({
    status,contentType:'application/json',
    headers:{'Cache-Control':'no-store'},
    body:JSON.stringify(code
      ?{success:false,code,message:'Fixture response rejected.',errors:[],correlationId:'fixture',timestamp:new Date().toISOString()}
      :{success:true,message:'Fixture operation succeeded.',data,timestamp:new Date().toISOString()}),
  });
  const valid=(route:Route)=>!!route.request().headers()['authorization']?.startsWith('Bearer ');
  await context.route('**/api/v1/suppliers**',async route=>{
    const req=route.request(), url=new URL(req.url()),parts=url.pathname.split('/').filter(Boolean);
    const id=parts[3],deactivate=parts[4]==='deactivate';
    if(!valid(route))return reply(route,401,null,'UNAUTHENTICATED');
    if(options.cashier)return reply(route,403,null,'FORBIDDEN');
    if(req.method()==='GET'&&!id){
      const search=(url.searchParams.get('search')??'').toLowerCase();
      const active=url.searchParams.get('active');
      const rows=suppliers.filter(s=>(active===null||String(s.active)===active)
        && (s.name.toLowerCase().includes(search)||(s.gstin??'').toLowerCase().includes(search)));
      const page=Number(url.searchParams.get('page')??0),size=Number(url.searchParams.get('size')??20);
      return reply(route,200,{items:rows.slice(page*size,page*size+size),page,size,totalElements:rows.length});
    }
    const row=suppliers.find(s=>s.id===id);
    if(req.method()==='GET')return row?reply(route,200,row):reply(route,404,null,'NOT_FOUND');
    const body=req.postDataJSON() as Record<string,unknown>;
    if(!id&&req.method()==='POST'){
      const added:Supplier={id:String(next++),name:body['name'] as string,
        phone:body['phone'] as string|null,gstin:body['gstin'] as string|null,
        address:body['address'] as string|null,active:true,version:'0'};
      suppliers.unshift(added);
      return reply(route,200,added);
    }
    if(!row)return reply(route,404,null,'NOT_FOUND');
    if(req.headers()['if-match']!==`"${row.version}"`)return reply(route,409,null,'VERSION_CONFLICT');
    if(deactivate){row.active=false;row.version=String(Number(row.version)+1);return reply(route,200,row);}
    if(!row.active)return reply(route,409,null,'RESOURCE_INACTIVE');
    Object.assign(row,body);row.version=String(Number(row.version)+1);
    return reply(route,200,row);
  });
  const product={
    id:'77',sku:'WIRE-1',name:'Copper wire',categoryId:'1',categoryName:'Cables',
    brandId:null,brandName:null,baseUnitId:'1',baseUnitCode:'MTR',baseUnitName:'Metre',
    fractional:true,taxRateId:'1',taxRateCode:'F-12',taxRate:'12.0000',hsn:'',warrantyMonths:0,active:true,version:'0',
  };
  await context.route(/\/api\/v1\/products(?:\?|$)/,async route=>{
    if(!valid(route))return reply(route,401,null,'UNAUTHENTICATED');
    const url=new URL(route.request().url());
    const page=Number(url.searchParams.get('page')??0),size=Number(url.searchParams.get('size')??20);
    const search=(url.searchParams.get('search')??'').toLowerCase();
    const items=`${product.name} ${product.sku}`.toLowerCase().includes(search)?[product]:[];
    return reply(route,200,{items:items.slice(page*size,page*size+size),page,size,totalElements:items.length});
  });
  await context.route('**/api/v1/purchases/receipts**',async route=>{
    const req=route.request(),url=new URL(req.url()),parts=url.pathname.split('/').filter(Boolean);
    const id=parts[4];
    if(!valid(route))return reply(route,401,null,'UNAUTHENTICATED');
    if(options.cashier)return reply(route,403,null,'FORBIDDEN');
    if(req.method()==='GET'&&id){
      const row=receipts.find(r=>r.summary.id===id);
      return row?reply(route,200,row):reply(route,404,null,'NOT_FOUND');
    }
    if(req.method()==='GET'){
      const search=(url.searchParams.get('search')??'').toLowerCase();
      const rows=receipts.filter(r=>r.summary.documentReference.toLowerCase().includes(search)
        ||r.summary.supplierName.toLowerCase().includes(search));
      const page=Number(url.searchParams.get('page')??0),size=Number(url.searchParams.get('size')??20);
      return reply(route,200,{items:rows.slice(page*size,page*size+size).map(r=>r.summary),
        totalElements:rows.length,page,size});
    }
    const body=req.postDataJSON() as Record<string,unknown>;
    writes.push({body,key:req.headers()['idempotency-key'],bearer:req.headers()['authorization']});
    if(receipts.some(r=>r.summary.supplierId===body['supplierId']
      &&r.summary.documentReference===body['documentReference'])){
      return reply(route,409,null,'DUPLICATE_REFERENCE');
    }
    const supplier=suppliers.find(s=>s.id===body['supplierId']);
    if(!supplier)return reply(route,404,null,'NOT_FOUND');
    const input=body['items'] as {productId:string;quantity:string;unitCost:string}[];
    const items=input.map((row,index)=>({
      id:String(index+1),productId:row.productId,sku:product.sku,productName:product.name,
      unitCode:product.baseUnitCode,quantity:Number(row.quantity).toFixed(6),
      unitCost:Number(row.unitCost).toFixed(4),
      lineTotal:(Number(row.quantity)*Number(row.unitCost)).toFixed(4),
    }));
    const summary:ReceiptSummary={id:String(receipts.length+1),supplierId:supplier.id,supplierName:supplier.name,
      documentReference:body['documentReference'] as string,documentDate:body['documentDate'] as string,
      totalCost:items.reduce((sum,x)=>sum+Number(x.lineTotal),0).toFixed(4),
      lineCount:items.length,postedAt:'2026-12-01T12:00:00Z'};
    const result:Receipt={summary,items,replayed:false};
    receipts.unshift(result);
    if(failedNext){failedNext=false;return route.abort('failed');}
    return reply(route,200,result);
  });
  return {auth,suppliers,receipts,writes,failNextReceipt:()=>{failedNext=true;}};
}
