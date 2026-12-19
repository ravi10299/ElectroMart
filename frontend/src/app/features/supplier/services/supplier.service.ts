import { Injectable, inject } from '@angular/core';

import { HttpClient, HttpParams } from '@angular/common/http';

import { Observable, map } from 'rxjs';

import { SUPPLIER_API } from '../../../core/constants/api.constants';

import { ApiResponse } from '../../../shared/models/api-response.model';

import { PageResponse } from '../../../shared/models/page-response.model';

import {
  SupplierRequest,
  SupplierResponse,
  SupplierFilters,
  SupplierStatusRequest,
} from '../models/supplier.model';

@Injectable({
  providedIn: 'root',
})
export class SupplierService {
  private readonly http = inject(HttpClient);

  // Get Suppliers

  getSuppliers(
    page: number,
    size: number,
    filters: SupplierFilters,
  ): Observable<PageResponse<SupplierResponse>> {
    let params = new HttpParams()

      .set('page', page)

      .set('size', size)

      .set('search', filters.search);

    if (filters.active !== null) {
      params = params.set('active', filters.active);
    }

    return this.http

      .get<ApiResponse<PageResponse<SupplierResponse>>>(
        SUPPLIER_API.BASE,

        { params },
      )

      .pipe(map((response) => this.unwrap(response)));
  }

  // Get Supplier By ID

  getSupplier(id: number): Observable<SupplierResponse> {
    return this.http

      .get<ApiResponse<SupplierResponse>>(`${SUPPLIER_API.BASE}/${id}`)

      .pipe(map((response) => this.unwrap(response)));
  }

  // Create Supplier

  createSupplier(request: SupplierRequest): Observable<SupplierResponse> {
    return this.http

      .post<ApiResponse<SupplierResponse>>(SUPPLIER_API.BASE, request)

      .pipe(map((response) => this.unwrap(response)));
  }

  // Update Supplier

  updateSupplier(id: number, request: SupplierRequest): Observable<SupplierResponse> {
    return this.http

      .put<ApiResponse<SupplierResponse>>(`${SUPPLIER_API.BASE}/${id}`, request)

      .pipe(map((response) => this.unwrap(response)));
  }

  // Update Status

  updateStatus(id: number, request: SupplierStatusRequest): Observable<SupplierResponse> {
    return this.http

      .patch<ApiResponse<SupplierResponse>>(`${SUPPLIER_API.BASE}/${id}/status`, request)

      .pipe(map((response) => this.unwrap(response)));
  }

  private unwrap<T>(response: ApiResponse<T>): T {
    if (!response.success || response.data === null) {
      throw new Error(response.message);
    }

    return response.data;
  }
}
