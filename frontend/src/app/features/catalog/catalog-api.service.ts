import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpErrorResponse, HttpHeaders, HttpParams } from '@angular/common/http';
import { Observable, TimeoutError, catchError, map, throwError, timeout } from 'rxjs';
import { AuthProblem } from '../../core/auth';
import { ApiEnvelope } from '../../core/auth/auth.models';
import { CatalogInputs, CatalogKind, CatalogPage, CatalogQuery, CatalogRecord, CatalogRecords } from './catalog.models';

export class CatalogProblem extends Error {
  constructor(readonly code: string, message: string, readonly uncertain = false) {
    super(message);
    this.name = 'CatalogProblem';
  }
}

const ERROR_MESSAGES: Record<string, string> = {
  INVALID_REQUEST: 'Check the entered details. Some values are not accepted.',
  VALIDATION_ERROR: 'Check the entered details. Some values are not accepted.',
  PRECONDITION_REQUIRED: 'Reload this record before saving it.',
  VERSION_CONFLICT: 'Someone updated this record. Reload the latest version before saving again.',
  DUPLICATE_SKU: 'This SKU is already used. Choose a different SKU.',
  DUPLICATE_NAME: 'This name already exists, including inactive records. Choose a different name.',
  DUPLICATE_CODE: 'This code already exists. Choose a different code.',
  RESOURCE_INACTIVE: 'This record is inactive and cannot be changed.',
  REFERENCED_RECORD: 'This change is blocked because a product uses this record.',
  BASE_UNIT_IMMUTABLE: 'A product’s base unit cannot be changed. Keep the original unit.',
  INVALID_REFERENCE: 'One of the selected records is unavailable or inactive. Choose an active record.',
  NOT_FOUND: 'This record is no longer available to your account.',
  FORBIDDEN: 'Your account does not have permission to perform this action.',
  PASSWORD_CHANGE_REQUIRED: 'Change your password before opening the catalogue.',
  RATE_LIMITED: 'Too many requests. Wait a moment before trying again.',
  CATALOG_STORE_UNAVAILABLE: 'The catalogue is temporarily unavailable. Try again when the connection is restored.',
};

/** Typed catalogue transport. Mutations are sent once; the auth interceptor never replays them. */
@Injectable({ providedIn: 'root' })
export class CatalogApi {
  private readonly http = inject(HttpClient);

  list<K extends CatalogKind>(kind: K, query: CatalogQuery = {}): Observable<CatalogPage<CatalogRecords[K]>> {
    let params = new HttpParams().set('page', query.page ?? 0).set('size', query.size ?? 20)
      .set('sort', query.sort ?? 'id,desc');
    if (query.search) params = params.set('search', query.search);
    if (query.active !== undefined) params = params.set('active', query.active);
    return this.http.get<ApiEnvelope<CatalogPage<CatalogRecords[K]>>>(`/api/v1/${kind}`, { params }).pipe(
      timeout({ first: 15_000 }),
      map(response => {
        const data = this.data(response);
        if (!Array.isArray(data.items) || !Number.isSafeInteger(data.totalElements) || data.totalElements < 0) {
          throw this.invalidResponse();
        }
        data.items.forEach(record => this.record(record));
        return data;
      }),
      catchError(error => throwError(() => this.problem(error))),
    );
  }

  get<K extends CatalogKind>(kind: K, id: string): Observable<CatalogRecords[K]> {
    return this.http.get<ApiEnvelope<CatalogRecords[K]>>(this.url(kind, id)).pipe(
      timeout({ first: 15_000 }),
      map(response => this.record(this.data(response))),
      catchError(error => throwError(() => this.problem(error))),
    );
  }

  create<K extends CatalogKind>(kind: K, input: CatalogInputs[K]): Observable<CatalogRecords[K]> {
    return this.mutation(this.http.post<ApiEnvelope<CatalogRecords[K]>>(`/api/v1/${kind}`, input));
  }

  update<K extends CatalogKind>(kind: K, id: string, version: string, input: CatalogInputs[K]): Observable<CatalogRecords[K]> {
    return this.mutation(this.http.put<ApiEnvelope<CatalogRecords[K]>>(this.url(kind, id), input,
      { headers: this.versionHeader(version) }));
  }

  deactivate<K extends CatalogKind>(kind: K, id: string, version: string): Observable<CatalogRecords[K]> {
    return this.mutation(this.http.post<ApiEnvelope<CatalogRecords[K]>>(`${this.url(kind, id)}/deactivate`, {},
      { headers: this.versionHeader(version) }));
  }

  private mutation<T extends CatalogRecord>(request: Observable<ApiEnvelope<T>>): Observable<T> {
    return request.pipe(timeout({ first: 15_000 }), map(response => this.record(this.data(response))),
      catchError(error => throwError(() => this.problem(error, true))));
  }

  private data<T>(response: ApiEnvelope<T>): T {
    if (!response || response.success !== true || !('data' in response)) throw this.invalidResponse();
    return response.data;
  }

  private record<T extends CatalogRecord>(record: T): T {
    if (!record || typeof record.id !== 'string' || !/^[1-9][0-9]*$/.test(record.id)
      || typeof record.version !== 'string' || !/^(0|[1-9][0-9]*)$/.test(record.version)
      || typeof record.active !== 'boolean') throw this.invalidResponse();
    return record;
  }

  private url(kind: CatalogKind, id: string): string {
    if (!/^[1-9][0-9]*$/.test(id)) throw this.invalidResponse();
    return `/api/v1/${kind}/${id}`;
  }

  private versionHeader(version: string): HttpHeaders {
    if (!/^(0|[1-9][0-9]*)$/.test(version)) throw this.invalidResponse();
    return new HttpHeaders({ 'If-Match': `"${version}"` });
  }

  private invalidResponse(): CatalogProblem {
    return new CatalogProblem('INVALID_RESPONSE', 'The catalogue returned an unexpected response. Contact your administrator.');
  }

  private problem(error: unknown, mutation = false): CatalogProblem {
    if (error instanceof CatalogProblem && !(mutation && error.code === 'INVALID_RESPONSE')) return error;
    if (error instanceof AuthProblem) return new CatalogProblem(error.code, error.message);
    const status = error instanceof HttpErrorResponse ? error.status : 0;
    const uncertain = mutation && (status === 0 || status >= 500 || (status >= 200 && status < 300)
      || error instanceof TimeoutError || (error instanceof CatalogProblem && error.code === 'INVALID_RESPONSE'));
    if (uncertain) return new CatalogProblem('RESULT_UNCONFIRMED',
      'The result could not be confirmed. Refresh the catalogue and check this record before trying again.', true);
    const code = error instanceof HttpErrorResponse && typeof error.error?.code === 'string' ? error.error.code as string : '';
    const fallback = status === 401 ? 'Your session has ended. Sign in again.'
      : status === 403 ? 'Your account does not have permission to perform this action.'
      : status === 404 ? 'This record is no longer available.'
      : status === 0 || status >= 500 ? 'The catalogue could not be reached. Check your connection and try again.'
      : 'The request could not be completed. Check the entered details and try again.';
    return new CatalogProblem(Object.hasOwn(ERROR_MESSAGES, code) ? code : 'REQUEST_FAILED', ERROR_MESSAGES[code] ?? fallback);
  }
}
