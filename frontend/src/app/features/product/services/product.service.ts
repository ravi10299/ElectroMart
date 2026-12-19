import { Injectable, inject } from '@angular/core';

import { HttpClient, HttpParams } from '@angular/common/http';

import { Observable, map } from 'rxjs';

import { PRODUCT_API } from '../../../core/constants/api.constants';

import { ApiResponse } from '../../../shared/models/api-response.model';

import { PageResponse } from '../../../shared/models/page-response.model';

import {
  ProductRequest,
  ProductResponse,
  ProductOptionsResponse,
  ProductFilters,
  ProductStatusRequest,
} from '../models/product.model';

@Injectable({
  providedIn: 'root',
})
export class ProductService {
  private readonly http = inject(HttpClient);

  getProducts(
    page: number,
    size: number,
    filters: ProductFilters,
  ): Observable<PageResponse<ProductResponse>> {
    let params = new HttpParams()

      .set('page', page)

      .set('size', size)

      .set('search', filters.search);

    if (filters.categoryId !== null) {
      params = params.set('categoryId', filters.categoryId);
    }

    if (filters.brandId !== null) {
      params = params.set('brandId', filters.brandId);
    }

    if (filters.active !== null) {
      params = params.set('active', filters.active);
    }

    return this.http

      .get<ApiResponse<PageResponse<ProductResponse>>>(
        PRODUCT_API.BASE,

        { params },
      )

      .pipe(map((response) => this.unwrap(response)));
  }

  getOptions(): Observable<ProductOptionsResponse> {
    return this.http

      .get<ApiResponse<ProductOptionsResponse>>(PRODUCT_API.OPTIONS)

      .pipe(map((response) => this.unwrap(response)));
  }

  getProduct(id: number): Observable<ProductResponse> {
    return this.http

      .get<ApiResponse<ProductResponse>>(`${PRODUCT_API.BASE}/${id}`)

      .pipe(map((response) => this.unwrap(response)));
  }

  createProduct(request: ProductRequest): Observable<ProductResponse> {
    return this.http

      .post<ApiResponse<ProductResponse>>(PRODUCT_API.BASE, request)

      .pipe(map((response) => this.unwrap(response)));
  }

  updateProduct(id: number, request: ProductRequest): Observable<ProductResponse> {
    return this.http

      .put<ApiResponse<ProductResponse>>(`${PRODUCT_API.BASE}/${id}`, request)

      .pipe(map((response) => this.unwrap(response)));
  }

  updateStatus(id: number, request: ProductStatusRequest): Observable<ProductResponse> {
    return this.http

      .patch<ApiResponse<ProductResponse>>(`${PRODUCT_API.BASE}/${id}/status`, request)

      .pipe(map((response) => this.unwrap(response)));
  }

  private unwrap<T>(response: ApiResponse<T>): T {
    if (!response.success || response.data === null) {
      throw new Error(response.message);
    }

    return response.data;
  }
}
