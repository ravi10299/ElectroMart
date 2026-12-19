import { HttpClient, HttpErrorResponse } from '@angular/common/http';

import { Injectable, signal } from '@angular/core';

import { firstValueFrom } from 'rxjs';

import { API_BASE_URL } from '../constants/api.constants';

import type { ApiResponse } from '../../shared/models/api-response.model';

@Injectable()
export class OperationsService {
  busy = signal(false);

  error = signal('');

  rejected = false;

  constructor(private http: HttpClient) {}

  async call<T>(path: string, body?: object): Promise<T | null> {
    if (this.busy()) {
      return null;
    }

    this.busy.set(true);

    this.error.set('');

    this.rejected = false;

    try {
      const url = API_BASE_URL + path;

      const response = await firstValueFrom(
        body === undefined
          ? this.http.get<ApiResponse<T>>(url)
          : this.http.post<ApiResponse<T>>(url, body),
      );

      if (!response.success || response.data == null) {
        throw new Error(response.message);
      }

      return response.data;
    } catch (error) {
      if (error instanceof HttpErrorResponse) {
        this.rejected = [400, 403, 404, 409, 422].includes(error.status);

        this.error.set(error.error?.message || 'Request failed. Check connection and login.');
      } else {
        this.error.set('Could not confirm the result.');
      }

      return null;
    } finally {
      this.busy.set(false);
    }
  }
}
