import { inject, Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

import { ApiResponse } from '../../shared/models/api-response.model';
import { ApiTestResponse } from '../../shared/models/api-test.model';

@Injectable({
  providedIn: 'root',
})
export class ApiTestService {
  private readonly http = inject(HttpClient);

  private readonly apiUrl = 'http://localhost:8080/api/v1/hello';

  getMessage(): Observable<ApiResponse<ApiTestResponse>> {
    return this.http.get<ApiResponse<ApiTestResponse>>(this.apiUrl);
  }
}
