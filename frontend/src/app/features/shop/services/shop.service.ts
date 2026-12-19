import { Injectable, inject } from '@angular/core';

import { HttpClient } from '@angular/common/http';

import { Observable, map } from 'rxjs';

import { SHOP_API } from '../../../core/constants/api.constants';

import { ApiResponse } from '../../../shared/models/api-response.model';

import { ShopResponse, ShopUpdateRequest } from '../models/shop.model';

@Injectable({
  providedIn: 'root',
})
export class ShopService {
  private readonly http = inject(HttpClient);

  // Get current shop details

  getCurrentShop(): Observable<ShopResponse> {
    return this.http
      .get<ApiResponse<ShopResponse>>(SHOP_API.ME)
      .pipe(map((response) => this.unwrap(response)));
  }

  // Update current shop details

  updateCurrentShop(request: ShopUpdateRequest): Observable<ShopResponse> {
    return this.http
      .put<ApiResponse<ShopResponse>>(SHOP_API.ME, request)
      .pipe(map((response) => this.unwrap(response)));
  }

  // Extract actual response data

  private unwrap<T>(response: ApiResponse<T>): T {
    if (!response.success || response.data === null) {
      throw new Error(response.message);
    }

    return response.data;
  }
}
