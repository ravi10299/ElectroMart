import { Injectable, inject } from '@angular/core';

import { HttpClient, HttpParams } from '@angular/common/http';

import { Observable, map } from 'rxjs';

import { BRAND_API } from '../../../core/constants/api.constants';

import { ApiResponse } from '../../../shared/models/api-response.model';

import { PageResponse } from '../../../shared/models/page-response.model';

import { BrandResponse, BrandRequest, BrandStatusRequest } from '../models/brand.model';

@Injectable({
  providedIn: 'root',
})
export class BrandService {
  private readonly http = inject(HttpClient);

  // Get Brands

  getBrands(
    page: number = 0,

    size: number = 10,

    search: string = '',
  ): Observable<PageResponse<BrandResponse>> {
    const params = new HttpParams()

      .set('page', page)

      .set('size', size)

      .set('search', search);

    return this.http

      .get<ApiResponse<PageResponse<BrandResponse>>>(
        BRAND_API.BASE,

        { params },
      )

      .pipe(map((response) => this.unwrap(response)));
  }

  // Create Brand

  createBrand(request: BrandRequest): Observable<BrandResponse> {
    return this.http

      .post<ApiResponse<BrandResponse>>(
        BRAND_API.BASE,

        request,
      )

      .pipe(map((response) => this.unwrap(response)));
  }

  // Update Brand

  updateBrand(
    id: number,

    request: BrandRequest,
  ): Observable<BrandResponse> {
    return this.http

      .put<ApiResponse<BrandResponse>>(
        `${BRAND_API.BASE}/${id}`,

        request,
      )

      .pipe(map((response) => this.unwrap(response)));
  }

  // Update Brand Status

  updateStatus(
    id: number,

    request: BrandStatusRequest,
  ): Observable<BrandResponse> {
    return this.http

      .patch<ApiResponse<BrandResponse>>(
        `${BRAND_API.BASE}/${id}/status`,

        request,
      )

      .pipe(map((response) => this.unwrap(response)));
  }

  // Extract API Response

  private unwrap<T>(response: ApiResponse<T>): T {
    if (!response.success || response.data === null) {
      throw new Error(response.message);
    }

    return response.data;
  }
}
