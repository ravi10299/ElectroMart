import { Injectable, inject } from '@angular/core';

import { HttpClient, HttpParams } from '@angular/common/http';

import { Observable, map } from 'rxjs';

import { PURCHASE_API } from '../../../core/constants/api.constants';

import { ApiResponse } from '../../../shared/models/api-response.model';

import { PageResponse } from '../../../shared/models/page-response.model';

import { PurchaseRequest, PurchaseResponse, PurchaseSummary } from '../models/purchase.model';

@Injectable({
  providedIn: 'root',
})
export class PurchaseService {
  private readonly http = inject(HttpClient);

  getPurchases(
    page: number = 0,
    size: number = 10,
    search: string = '',
  ): Observable<PageResponse<PurchaseSummary>> {
    const params = new HttpParams()

      .set('page', page)

      .set('size', size)

      .set('search', search);

    return this.http

      .get<ApiResponse<PageResponse<PurchaseSummary>>>(
        PURCHASE_API.BASE,

        { params },
      )

      .pipe(map((response) => this.unwrap(response)));
  }

  getPurchase(id: number): Observable<PurchaseResponse> {
    return this.http

      .get<ApiResponse<PurchaseResponse>>(`${PURCHASE_API.BASE}/${id}`)

      .pipe(map((response) => this.unwrap(response)));
  }

  createPurchase(request: PurchaseRequest): Observable<PurchaseResponse> {
    return this.http

      .post<ApiResponse<PurchaseResponse>>(PURCHASE_API.BASE, request)

      .pipe(map((response) => this.unwrap(response)));
  }

  private unwrap<T>(response: ApiResponse<T>): T {
    if (!response.success || response.data === null) {
      throw new Error(response.message);
    }

    return response.data;
  }
}
