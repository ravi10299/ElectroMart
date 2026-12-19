import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { map, type Observable } from 'rxjs';

import { CUSTOMER_API } from '../../../core/constants/api.constants';
import type { ApiResponse } from '../../../shared/models/api-response.model';
import type { PageResponse } from '../../../shared/models/page-response.model';
import type { Customer, CustomerFilters, CustomerRequest } from '../models/customer.model';

@Injectable({ providedIn: 'root' })
export class CustomerService {
  private readonly http = inject(HttpClient);
  private readonly base = CUSTOMER_API.BASE;

  list(page: number, filters: CustomerFilters): Observable<PageResponse<Customer>> {
    let params = new HttpParams()
      .set('page', page)
      .set('size', 10)
      .set('search', filters.search.trim());

    if (filters.active !== null) {
      params = params.set('active', filters.active);
    }

    return this.http
      .get<ApiResponse<PageResponse<Customer>>>(this.base, { params })
      .pipe(map((response) => this.unwrap(response)));
  }

  get(id: number): Observable<Customer> {
    return this.http
      .get<ApiResponse<Customer>>(`${this.base}/${id}`)
      .pipe(map((response) => this.unwrap(response)));
  }

  create(request: CustomerRequest): Observable<Customer> {
    return this.http
      .post<ApiResponse<Customer>>(this.base, request)
      .pipe(map((response) => this.unwrap(response)));
  }

  update(id: number, request: CustomerRequest): Observable<Customer> {
    return this.http
      .put<ApiResponse<Customer>>(`${this.base}/${id}`, request)
      .pipe(map((response) => this.unwrap(response)));
  }

  setStatus(customer: Customer): Observable<Customer> {
    return this.http
      .patch<ApiResponse<Customer>>(`${this.base}/${customer.id}/status`, {
        active: !customer.active,
        version: customer.version,
      })
      .pipe(map((response) => this.unwrap(response)));
  }

  private unwrap<T>(response: ApiResponse<T>): T {
    if (!response?.success || response.data == null) {
      throw new Error(response?.message || 'Invalid customer response.');
    }
    return response.data;
  }
}
