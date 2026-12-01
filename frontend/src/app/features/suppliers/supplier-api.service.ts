import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpErrorResponse, HttpHeaders, HttpParams } from '@angular/common/http';
import { Observable, TimeoutError, catchError, map, throwError, timeout } from 'rxjs';
import { AuthProblem } from '../../core/auth';
import { ApiEnvelope } from '../../core/auth/auth.models';
import { isDecimalId } from '../trade/trade-validation';
import { Supplier, SupplierInput, SupplierPage } from './supplier.models';

export class SupplierProblem extends Error {
  constructor(readonly code: string, message: string, readonly uncertain = false) {
    super(message);
    this.name = 'SupplierProblem';
  }
}
const messages: Record<string,string> = {
  DUPLICATE_GSTIN: 'This GSTIN is already registered, even if that supplier is inactive.',
  VERSION_CONFLICT: 'Someone updated this supplier. Reload before editing.',
  RESOURCE_INACTIVE: 'This supplier is inactive and cannot be edited.',
  INVALID_REQUEST: 'Check supplier contact details and GSTIN format.',
  NOT_FOUND: 'Supplier no longer exists.',
  FORBIDDEN: 'Your account cannot manage suppliers.',
  SUPPLIER_STORE_UNAVAILABLE: 'Supplier data is temporarily unavailable.',
  PASSWORD_CHANGE_REQUIRED: 'Change your password before using suppliers.',
};
@Injectable({ providedIn: 'root' })
export class SupplierApi {
  private readonly http = inject(HttpClient);
  list(page=0, search='', active?: boolean): Observable<SupplierPage<Supplier>> {
    let params=this.page(page);
    if(search) params=params.set('search',search);
    if(active!==undefined) params=params.set('active',active);
    return this.read(this.http.get<ApiEnvelope<SupplierPage<Supplier>>>('/api/v1/suppliers',{params}),
      data => this.validatePage(data));
  }
  get(id:string): Observable<Supplier> {
    return this.read(this.http.get<ApiEnvelope<Supplier>>(this.url(id)), data => this.validate(data));
  }
  create(input:SupplierInput): Observable<Supplier> {
    return this.read(this.http.post<ApiEnvelope<Supplier>>('/api/v1/suppliers',input),
      data => this.validate(data),true);
  }
  update(id:string,version:string,input:SupplierInput): Observable<Supplier> {
    return this.read(this.http.put<ApiEnvelope<Supplier>>(this.url(id),input,
      {headers:this.version(version)}),data => this.validate(data),true);
  }
  deactivate(id:string,version:string): Observable<Supplier> {
    return this.read(this.http.post<ApiEnvelope<Supplier>>(this.url(id)+'/deactivate',{},
      {headers:this.version(version)}),data => this.validate(data),true);
  }
  private url(id:string):string {
    if(!isDecimalId(id))throw this.invalid();
    return '/api/v1/suppliers/'+id;
  }
  private version(version:string):HttpHeaders {
    if(!isDecimalId(version,true))throw this.invalid();
    return new HttpHeaders({'If-Match':`"${version}"`});
  }
  private page(page:number):HttpParams {
    if(!Number.isInteger(page)||page<0||page>10000)throw this.invalid();
    return new HttpParams().set('page',page).set('size',20);
  }
  private validate(data:Supplier):Supplier {
    if(!data || !isDecimalId(data.id) || !isDecimalId(data.version,true)
      || typeof data.name!=='string' || !data.name
      || typeof data.active!=='boolean'
      || (data.gstin!==null && typeof data.gstin!=='string')
      || (data.phone!==null && typeof data.phone!=='string')
      || (data.address!==null && typeof data.address!=='string'))throw this.invalid();
    return data;
  }
  private validatePage(data:SupplierPage<Supplier>):SupplierPage<Supplier> {
    if(!data || !Array.isArray(data.items)||!Number.isSafeInteger(data.page)||data.page<0
      || !Number.isSafeInteger(data.size)||data.size<1||data.size>100
      || !Number.isSafeInteger(data.totalElements)||data.totalElements<0
      || data.items.length>data.size)throw this.invalid();
    data.items.forEach(row=>this.validate(row));
    return data;
  }
  private invalid():SupplierProblem {
    return new SupplierProblem('INVALID_RESPONSE','Suppliers returned an unexpected response.');
  }
  private read<T>(req:Observable<ApiEnvelope<T>>,verify:(value:T)=>T,mutation=false):Observable<T> {
    return req.pipe(timeout({first:15000}),map(response=>{
      if(!response||response.success!==true||!('data' in response))throw this.invalid();
      return verify(response.data);
    }),catchError(error=>throwError(()=>this.problem(error,mutation))));
  }
  private problem(error:unknown,mutation:boolean):SupplierProblem {
    if(error instanceof SupplierProblem && !(mutation && error.code==='INVALID_RESPONSE'))return error;
    if(error instanceof AuthProblem)return new SupplierProblem(error.code,error.message);
    const status=error instanceof HttpErrorResponse?error.status:0;
    const unknown=mutation&&(status===0||status>=500||(status>=200&&status<300)
      ||error instanceof TimeoutError||(error instanceof SupplierProblem && error.code==='INVALID_RESPONSE'));
    if(unknown)return new SupplierProblem('RESULT_UNCONFIRMED',
      'The supplier may have been saved. Refresh and check the list before another change.',true);
    const code=error instanceof HttpErrorResponse&&typeof error.error?.code==='string'?error.error.code as string:'';
    const fallback=status===401?'Your session ended. Sign in again.'
      :status===403?messages['FORBIDDEN']
      :status>=500||status===0?'Suppliers could not be reached. Check the connection.'
      :'This supplier request was not accepted.';
    return new SupplierProblem(Object.hasOwn(messages,code)?code:'REQUEST_FAILED',messages[code]??fallback);
  }
}
