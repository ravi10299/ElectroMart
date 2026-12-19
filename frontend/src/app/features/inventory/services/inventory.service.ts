import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { map, type Observable } from 'rxjs';

import { INVENTORY_API } from '../../../core/constants/api.constants';
import type { ApiResponse } from '../../../shared/models/api-response.model';
import type { PageResponse } from '../../../shared/models/page-response.model';
import type {
  InventoryFilters,
  InventoryRow,
  InventorySummary,
  StockAdjustmentRequest,
  StockMovementResponse,
} from '../models/inventory.model';

@Injectable({ providedIn: 'root' })
export class InventoryService {
  private readonly http = inject(HttpClient);

  getInventory(
    page: number,
    size: number,
    filters: InventoryFilters,
  ): Observable<PageResponse<InventoryRow>> {
    let params = new HttpParams()
      .set('page', page)
      .set('size', size)
      .set('search', filters.search.trim())
      .set('status', filters.status);

    if (filters.categoryId !== null) {
      params = params.set('categoryId', filters.categoryId);
    }

    return this.http
      .get<ApiResponse<PageResponse<InventoryRow>>>(INVENTORY_API.BASE, { params })
      .pipe(map((response) => this.unwrap(response)));
  }

  getSummary(): Observable<InventorySummary> {
    return this.http
      .get<ApiResponse<InventorySummary>>(INVENTORY_API.SUMMARY)
      .pipe(map((response) => this.unwrap(response)));
  }

  getMovements(
    productId: number,
    page = 0,
    size = 10,
  ): Observable<PageResponse<StockMovementResponse>> {
    const params = new HttpParams().set('page', page).set('size', size);
    return this.http
      .get<ApiResponse<PageResponse<StockMovementResponse>>>(
        `${INVENTORY_API.BASE}/${productId}/movements`,
        { params },
      )
      .pipe(map((response) => this.unwrap(response)));
  }

  adjustStock(request: StockAdjustmentRequest): Observable<StockMovementResponse> {
    return this.http
      .post<ApiResponse<StockMovementResponse>>(INVENTORY_API.ADJUSTMENTS, request)
      .pipe(map((response) => this.unwrap(response)));
  }

  private unwrap<T>(response: ApiResponse<T>): T {
    if (!response?.success || response.data == null) {
      throw new Error(response?.message || 'Invalid inventory response.');
    }
    return response.data;
  }
}
