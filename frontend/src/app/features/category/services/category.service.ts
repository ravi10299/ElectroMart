import { Injectable, inject } from '@angular/core';

import { HttpClient, HttpParams } from '@angular/common/http';

import { Observable, map } from 'rxjs';

import { CATEGORY_API } from '../../../core/constants/api.constants';

import { ApiResponse } from '../../../shared/models/api-response.model';

import { PageResponse } from '../../../shared/models/page-response.model';

import { CategoryResponse, CategoryRequest, CategoryStatusRequest } from '../models/category.model';

@Injectable({
  providedIn: 'root',
})
export class CategoryService {
  private readonly http = inject(HttpClient);

  // Get Categories

  getCategories(
    page: number = 0,

    size: number = 10,

    search: string = '',
  ): Observable<PageResponse<CategoryResponse>> {
    const params = new HttpParams()

      .set('page', page)

      .set('size', size)

      .set('search', search);

    return this.http

      .get<ApiResponse<PageResponse<CategoryResponse>>>(
        CATEGORY_API.BASE,

        { params },
      )

      .pipe(map((response) => this.unwrap(response)));
  }

  // Create Category

  createCategory(request: CategoryRequest): Observable<CategoryResponse> {
    return this.http

      .post<ApiResponse<CategoryResponse>>(
        CATEGORY_API.BASE,

        request,
      )

      .pipe(map((response) => this.unwrap(response)));
  }

  // Update Category

  updateCategory(
    id: number,

    request: CategoryRequest,
  ): Observable<CategoryResponse> {
    return this.http

      .put<ApiResponse<CategoryResponse>>(
        `${CATEGORY_API.BASE}/${id}`,

        request,
      )

      .pipe(map((response) => this.unwrap(response)));
  }

  // Activate or Deactivate Category

  updateStatus(
    id: number,

    request: CategoryStatusRequest,
  ): Observable<CategoryResponse> {
    return this.http

      .patch<ApiResponse<CategoryResponse>>(
        `${CATEGORY_API.BASE}/${id}/status`,

        request,
      )

      .pipe(map((response) => this.unwrap(response)));
  }

  // Extract Response Data

  private unwrap<T>(response: ApiResponse<T>): T {
    if (!response.success || response.data === null) {
      throw new Error(response.message);
    }

    return response.data;
  }
}
