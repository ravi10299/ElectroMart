import { HttpClient } from '@angular/common/http';
import { Injectable } from '@angular/core';

import { map, type Observable } from 'rxjs';

import { API_BASE_URL } from '../../../core/constants/api.constants';

import type { ApiResponse } from '../../../shared/models/api-response.model';

import type { Account, Ledger, Payment } from '../models/credit.model';

@Injectable({
  providedIn: 'root',
})
export class CreditService {
  private readonly base = API_BASE_URL + '/credit';

  constructor(private readonly http: HttpClient) {}

  search(search: string, page: number): Observable<Account[]> {
    return this.http
      .get<ApiResponse<Account[]>>(
        this.base,

        {
          params: {
            search: search.trim(),
            page: page,
          },
        },
      )
      .pipe(map((response) => this.unwrap(response)));
  }

  ledger(id: number): Observable<Ledger> {
    return this.http
      .get<ApiResponse<Ledger>>(this.base + '/' + id)
      .pipe(map((response) => this.unwrap(response)));
  }

  pay(id: number, payment: Payment): Observable<Ledger> {
    return this.http
      .post<ApiResponse<Ledger>>(
        this.base + '/' + id + '/payments',

        payment,
      )
      .pipe(map((response) => this.unwrap(response)));
  }

  private unwrap<T>(response: ApiResponse<T>): T {
    if (!response.success || response.data == null) {
      throw new Error(response.message || 'Invalid response');
    }

    return response.data;
  }
}
