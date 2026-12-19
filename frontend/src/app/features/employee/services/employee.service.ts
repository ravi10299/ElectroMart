import { Injectable, inject } from '@angular/core';

import { HttpClient, HttpParams } from '@angular/common/http';

import { Observable, map } from 'rxjs';

import { EMPLOYEE_API } from '../../../core/constants/api.constants';

import { ApiResponse } from '../../../shared/models/api-response.model';

import { PageResponse } from '../../../shared/models/page-response.model';

import {
  EmployeeResponse,
  EmployeeCreateRequest,
  EmployeeUpdateRequest,
  EmployeeStatusRequest,
  EmployeePasswordRequest,
} from '../models/employee.model';

@Injectable({
  providedIn: 'root',
})
export class EmployeeService {
  private readonly http = inject(HttpClient);

  // Get Employees

  getEmployees(
    page: number = 0,

    size: number = 10,

    search: string = '',
  ): Observable<PageResponse<EmployeeResponse>> {
    const params = new HttpParams()

      .set('page', page)

      .set('size', size)

      .set('search', search);

    return this.http

      .get<ApiResponse<PageResponse<EmployeeResponse>>>(
        EMPLOYEE_API.BASE,

        { params },
      )

      .pipe(map((response) => this.unwrap(response)));
  }

  // Create Employee

  createEmployee(request: EmployeeCreateRequest): Observable<EmployeeResponse> {
    return this.http

      .post<ApiResponse<EmployeeResponse>>(
        EMPLOYEE_API.BASE,

        request,
      )

      .pipe(map((response) => this.unwrap(response)));
  }

  // Update Employee

  updateEmployee(
    id: number,

    request: EmployeeUpdateRequest,
  ): Observable<EmployeeResponse> {
    return this.http

      .put<ApiResponse<EmployeeResponse>>(
        `${EMPLOYEE_API.BASE}/${id}`,

        request,
      )

      .pipe(map((response) => this.unwrap(response)));
  }

  // Update Account Status

  updateStatus(
    id: number,

    request: EmployeeStatusRequest,
  ): Observable<EmployeeResponse> {
    return this.http

      .patch<ApiResponse<EmployeeResponse>>(
        `${EMPLOYEE_API.BASE}/${id}/status`,

        request,
      )

      .pipe(map((response) => this.unwrap(response)));
  }

  // Reset Password

  resetPassword(
    id: number,

    request: EmployeePasswordRequest,
  ): Observable<EmployeeResponse> {
    return this.http

      .put<ApiResponse<EmployeeResponse>>(
        `${EMPLOYEE_API.BASE}/${id}/password`,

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
