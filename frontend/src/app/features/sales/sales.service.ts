import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { map } from 'rxjs';

import { API_BASE_URL } from '../../core/constants/api.constants';

import type { ApiResponse } from '../../shared/models/api-response.model';

import type { Receipt } from '../billing/billing.service';

export interface Filters {
  search: string;
  from: string;
  to: string;
  mode: string;
}

export interface SalesPage {
  page: number;

  pages: number;

  rows: {
    id: number;
    createdAt: string;
    customer: string;
    mode: string;
    gst: number;
    total: number;
  }[];

  totals: {
    count: number;
    total: number;
    gst: number;
    cash: number;
    upi: number;
    card: number;
  };
}

@Injectable({
  providedIn: 'root',
})
export class SalesService {
  private http = inject(HttpClient);

  private url = API_BASE_URL + '/sales';

  list(filters: Filters, page: number) {
    const params: Record<string, string | number> = {
      page,
      size: 10,
    };

    if (filters.search.trim()) {
      params['search'] = filters.search.trim();
    }

    if (filters.from) {
      params['from'] = filters.from;
    }

    if (filters.to) {
      params['to'] = filters.to;
    }

    if (filters.mode) {
      params['mode'] = filters.mode;
    }

    return this.http
      .get<ApiResponse<SalesPage>>(this.url, { params })
      .pipe(map((response) => this.unwrap(response)));
  }

  receipt(id: number) {
    return this.http
      .get<ApiResponse<Receipt>>(this.url + '/' + id)
      .pipe(map((response) => this.unwrap(response)));
  }

  private unwrap<T>(response: ApiResponse<T>): T {
    if (!response.success || response.data == null) {
      throw new Error(response.message || 'Invalid response');
    }

    return response.data;
  }
}
