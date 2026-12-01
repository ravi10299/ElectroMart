import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpErrorResponse, HttpHeaders, HttpParams } from '@angular/common/http';
import { Observable, TimeoutError, catchError, map, throwError, timeout } from 'rxjs';
import { AuthProblem } from '../../core/auth';
import { ApiEnvelope } from '../../core/auth/auth.models';
import { isDecimalId } from '../trade/trade-validation';
import { GoodsReceipt, GoodsReceiptInput, GoodsReceiptPage, GoodsReceiptSummary,
  GOODS_COST_RESPONSE, GOODS_QUANTITY_RESPONSE } from './purchase.models';

export class PurchaseProblem extends Error {
  constructor(readonly code:string,message:string,readonly uncertain=false) {
    super(message);this.name='PurchaseProblem';
  }
}
const errors:Record<string,string>={
  DUPLICATE_REFERENCE:'This supplier document reference was already received. Review existing goods receipts.',
  IDEMPOTENCY_CONFLICT:'This request key was already used for different goods.',
  SUPPLIER_INACTIVE:'This supplier is inactive. Choose an active supplier.',
  PRODUCT_INACTIVE:'One product or a linked category, brand or unit is inactive.',
  INVALID_QUANTITY:'This product must be received in whole base units.',
  DUPLICATE_PRODUCT:'A product appears more than once. Combine its quantities.',
  AMOUNT_TOO_LARGE:'The stock quantity or reference amount is too large.',
  INVALID_REQUEST:'Check the supplier, document date, quantities and per-unit costs.',
  NOT_FOUND:'This goods receipt was not found.',
  FORBIDDEN:'Your account cannot view or post purchasing costs.',
  PURCHASE_STORE_UNAVAILABLE:'Goods receiving is temporarily unavailable.',
  PASSWORD_CHANGE_REQUIRED:'Change your password before using purchases.',
};
@Injectable({providedIn:'root'})
export class PurchaseApi {
  private readonly http=inject(HttpClient);
  list(page=0,search=''):Observable<GoodsReceiptPage<GoodsReceiptSummary>> {
    if(!Number.isInteger(page)||page<0||page>10000)throw this.invalid();
    let params=new HttpParams().set('page',page).set('size',20);
    if(search)params=params.set('search',search);
    return this.read(this.http.get<ApiEnvelope<GoodsReceiptPage<GoodsReceiptSummary>>>(
      '/api/v1/purchases/receipts',{params}),value=>this.page(value));
  }
  get(id:string):Observable<GoodsReceipt> {
    if(!isDecimalId(id))throw this.invalid();
    return this.read(this.http.get<ApiEnvelope<GoodsReceipt>>('/api/v1/purchases/receipts/'+id),
      value=>this.receipt(value));
  }
  post(key:string,input:GoodsReceiptInput):Observable<GoodsReceipt> {
    if(!/^[0-9a-f-]{36}$/.test(key))throw this.invalid();
    return this.read(this.http.post<ApiEnvelope<GoodsReceipt>>('/api/v1/purchases/receipts',input,
      {headers:new HttpHeaders({'Idempotency-Key':key})}),value=>this.receipt(value),true);
  }
  private receipt(value:GoodsReceipt):GoodsReceipt {
    if(!value||!value.summary||!Array.isArray(value.items)||typeof value.replayed!=='boolean')
      throw this.invalid();
    this.summary(value.summary);
    if(value.items.length!==value.summary.lineCount)throw this.invalid();
    for(const row of value.items) {
      if(!row || !isDecimalId(row.id)||!isDecimalId(row.productId)
        ||typeof row.sku!=='string'||typeof row.productName!=='string'||typeof row.unitCode!=='string'
        ||!GOODS_QUANTITY_RESPONSE.test(row.quantity)||!GOODS_COST_RESPONSE.test(row.unitCost)
        ||!GOODS_COST_RESPONSE.test(row.lineTotal))throw this.invalid();
    }
    return value;
  }
  private summary(value:GoodsReceiptSummary):GoodsReceiptSummary {
    if(!value||!isDecimalId(value.id)||!isDecimalId(value.supplierId)
      ||typeof value.supplierName!=='string'||typeof value.documentReference!=='string'
      ||!/^\d{4}-\d{2}-\d{2}$/.test(value.documentDate)
      ||!GOODS_COST_RESPONSE.test(value.totalCost)
      ||!Number.isInteger(value.lineCount)||value.lineCount<1||value.lineCount>50
      ||typeof value.postedAt!=='string'||!Number.isFinite(Date.parse(value.postedAt)))throw this.invalid();
    return value;
  }
  private page(value:GoodsReceiptPage<GoodsReceiptSummary>):GoodsReceiptPage<GoodsReceiptSummary> {
    if(!value||!Array.isArray(value.items)||!Number.isSafeInteger(value.totalElements)||value.totalElements<0
      ||!Number.isInteger(value.page)||value.page<0||!Number.isInteger(value.size)||value.size<1||value.size>100
      ||value.items.length>value.size)throw this.invalid();
    value.items.forEach(item=>this.summary(item));
    return value;
  }
  private invalid():PurchaseProblem {
    return new PurchaseProblem('INVALID_RESPONSE','Goods receiving returned an unexpected response.');
  }
  private read<T>(req:Observable<ApiEnvelope<T>>,check:(value:T)=>T,mutation=false):Observable<T> {
    return req.pipe(timeout({first:20000}),map(res=>{
      if(!res||res.success!==true||!('data' in res))throw this.invalid();
      return check(res.data);
    }),catchError(error=>throwError(()=>this.problem(error,mutation))));
  }
  private problem(error:unknown,mutation:boolean):PurchaseProblem {
    if(error instanceof PurchaseProblem && !(mutation&&error.code==='INVALID_RESPONSE'))return error;
    if(error instanceof AuthProblem)return new PurchaseProblem(error.code,error.message);
    const status=error instanceof HttpErrorResponse?error.status:0;
    const uncertain=mutation&&(status===0||status>=500||(status>=200&&status<300)
      ||error instanceof TimeoutError||(error instanceof PurchaseProblem&&error.code==='INVALID_RESPONSE'));
    if(uncertain)return new PurchaseProblem('RESULT_UNCONFIRMED',
      'Goods may have been received and stock increased. DO NOT post again. Search existing receipts by supplier reference.',true);
    const code=error instanceof HttpErrorResponse&&typeof error.error?.code==='string'?error.error.code as string:'';
    const fallback=status===401?'Your session ended. Sign in again.'
      :status===403?errors['FORBIDDEN']
      :status>=500||status===0?'Goods receiving could not be reached. Check the connection.'
      :'Goods receipt could not be accepted.';
    return new PurchaseProblem(Object.hasOwn(errors,code)?code:'REQUEST_FAILED',errors[code]??fallback);
  }
}
