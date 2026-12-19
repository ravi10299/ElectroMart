import { HttpClient } from '@angular/common/http';

import { Injectable, inject } from '@angular/core';

import { map } from 'rxjs';

import { API_BASE_URL } from '../../core/constants/api.constants';

import type { ApiResponse } from '../../shared/models/api-response.model';

export interface ProductRow {
  id: number;
  name: string;
  sku: string;
  unit: string;
  price: number;
  stock: number;
}

export interface Cart {
  customerId: number | null;

  mode: 'CASH' | 'UPI' | 'CARD' | 'CREDIT';

  items: {
    productId: number;

    quantity: number;

    discount: number;
  }[];
}

export interface Payment {
  cart: Cart;

  requestId: string;

  quoteId: string;
}

export interface Bill {
  shop: string;

  customer: string;

  mode: string;

  gross: number;

  discount: number;

  gst: number;

  total: number;

  lines: {
    productId: number;
    name: string;
    sku: string;
    unit: string;
    price: number;
    quantity: number;
    discount: number;
    rate: number;
    gst: number;
    total: number;
  }[];
}

export interface Preview {
  quoteId: string;

  bill: Bill;
}

export interface Receipt {
  id: number;

  createdAt: string;

  bill: Bill;
}

@Injectable({
  providedIn: 'root',
})
export class BillingService {
  private http = inject(HttpClient);

  private url = API_BASE_URL + '/billing';

  products(search: string) {
    return this.http
      .get<ApiResponse<ProductRow[]>>(
        this.url + '/products',

        {
          params: {
            search: search.trim(),
          },
        },
      )
      .pipe(map((response) => this.unwrap(response)));
  }

  preview(cart: Cart) {
    return this.http
      .post<ApiResponse<Preview>>(
        this.url + '/preview',

        cart,
      )
      .pipe(map((response) => this.unwrap(response)));
  }

  checkout(payment: Payment) {
    return this.http
      .post<ApiResponse<Receipt>>(
        this.url + '/checkout',

        payment,
      )
      .pipe(map((response) => this.unwrap(response)));
  }

  private unwrap<T>(response: ApiResponse<T>): T {
    if (!response?.success || response.data == null) {
      throw new Error(response?.message || 'Invalid response');
    }

    return response.data;
  }
}
