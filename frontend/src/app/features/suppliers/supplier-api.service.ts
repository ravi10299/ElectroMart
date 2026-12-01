import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpErrorResponse, HttpHeaders, HttpParams } from '@angular/common/http';
import { Observable, TimeoutError, catchError, map, throwError, timeout } from 'rxjs';
import { AuthProblem } from '../../core/auth';
import { ApiEnvelope } from '../../core/auth/auth.models';
import { Supplier, SupplierInput, SupplierPage, SupplierQuery, supplierId } from './supplier.models';

export class SupplierProblem extends Error {
  constructor(readonly code: string, message: string, readonly uncertain=false) {
    super(message);
    this.name='SupplierProblem';
  }
}

const messages: Record<string,string> = {
  INVALID_REQUEST: 'Check the supplier name, phone, address and GSTIN.',
  DUPLICATE_SUPPLIER: 'This supplier name or GSTIN already exists (including inactive records).',
  VERSION_CONFLICT: 'Someone updated this supplier. Reload latest details before saving.',
  RESOURCE_INACTIVE: 'An inactive supplier cannot be changed.',
  NOT_FOUND: 'This supplier is no longer available.',
  FORBIDDEN: 'Your account cannot access supplier details.',
  PASSWORD_CHANGE_REQUIRED: 'Change your password before opening suppliers.',
  PRECONDITION_REQUIRED: 'Reload the supplier before saving.',
  SUPPLIER_STORE_UNAVAILABLE: 'Suppliers are temporarily unavailable. Check the connection.',
};

@Injectable({ providedIn: 'root' })
export class SupplierApi {
  private readonly http=inject(HttpClient);
  list(query: SupplierQuery = {}): Observable<SupplierPage> {
    let params=new HttpParams().set('page',query.page ?? 0).set('size',query.size ?? 20);
    if(query.search) params=params.set('search',query.search);
    if(query.active !== undefined) params=params.set('active',query.active);
    return this.read(this.http.get<ApiEnvelope<SupplierPage>>('/api/v1/suppliers',{params}),
      result=>this.page(result));
  }
  get(id:string): Observable<Supplier> {
    return this.read(this.http.get<ApiEnvelope<Supplier>>(this.url(id)),result=>this.record(result));
  }
  create(input:SupplierInput): Observable<Supplier> {
    return this.read(this.http.post<ApiEnvelope<Supplier>>('/api/v1/suppliers',input),
      result=>this.record(result),true);
  }
  update(id:string,version:string,input:SupplierInput): Observable<Supplier> {
    return this.read(this.http.put<ApiEnvelope<Supplier>>(this.url(id),input,
      { headers: this.versionHeader(version) }),result=>this.record(result),true);
  }
  deactivate(id:string,version:string): Observable<Supplier> {
    return this.read(this.http.post<ApiEnvelope<Supplier>>(`${this.url(id)}/deactivate`,{},
      { headers: this.versionHeader(version) }),result=>this.record(result),true);
  }
  private page(value:SupplierPage):SupplierPage {
    if(!value||!Array.isArray(value.items)||!Number.isSafeInteger(value.page)||value.page<0||value.page>10000
      ||!Number.isSafeInteger(value.size)||value.size<1||value.size>100
      ||!Number.isSafeInteger(value.totalElements)||value.totalElements<0
      ||value.items.length>value.size||value.items.length>value.totalElements)throw this.invalid();
    value.items.forEach(item=>this.record(item));
    return value;
  }
  private record(record:Supplier):Supplier {
    if(!record||!supplierId(record.id)||!supplierId(record.version,true)
      ||typeof record.name!=='string'||!record.name.length||record.name.length>400
      ||(record.phone!==null && typeof record.phone!=='string')
      ||(record.gstin!==null && typeof record.gstin!=='string')
      ||(record.address!==null && typeof record.address!=='string')
      ||typeof record.active!=='boolean')throw this.invalid();
    return record;
  }
  private url(id:string):string {
    if(!supplierId(id))throw this.invalid();
    return `/api/v1/suppliers/${id}`;
  }
  private versionHeader(version:string):HttpHeaders {
    if(!supplierId(version,true))throw this.invalid();
    return new HttpHeaders({'If-Match':`"${version}"`});
  }
  private read<T>(request:Observable<ApiEnvelope<T>>,validate:(value:T)=>T,mutation=false):Observable<T> {
    return request.pipe(timeout({first:15_000}),map(response=>{
      if(!response||response.success!==true||!('data' in response))throw this.invalid();
      return validate(response.data);
    }),catchError(error=>throwError(()=>this.problem(error,mutation))));
  }
  private invalid():SupplierProblem {
    return new SupplierProblem('INVALID_RESPONSE','Suppliers returned an unexpected response. Contact the administrator.');
  }
  private problem(error:unknown,mutation:boolean):SupplierProblem {
    if(error instanceof SupplierProblem && !(mutation&&error.code==='INVALID_RESPONSE'))return error;
    if(error instanceof AuthProblem)return new SupplierProblem(error.code,error.message);
    const status=error instanceof HttpErrorResponse?error.status:0;
    if(mutation&&(status===0||status>=500||(status>=200&&status<300)
      ||error instanceof TimeoutError
      ||(error instanceof SupplierProblem&&error.code==='INVALID_RESPONSE'))) {
      return new SupplierProblem('RESULT_UNCONFIRMED',
        'The result may have been saved. Close this form, refresh the supplier list, and check before making another change.',true);
    }
    const code=error instanceof HttpErrorResponse&&typeof error.error?.code==='string'?error.error.code as string:'';
    const fallback=status===401?'Your session has expired. Sign in again.'
      :status===403?messages['FORBIDDEN']
      :status>=500||status===0?'Cannot connect to suppliers right now.'
      :'The request could not be completed.';
    return new SupplierProblem(Object.hasOwn(messages,code)?code:'REQUEST_FAILED',messages[code]??fallback);
  }
}
