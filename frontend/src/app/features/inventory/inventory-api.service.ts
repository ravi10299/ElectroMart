import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpErrorResponse, HttpHeaders, HttpParams } from '@angular/common/http';
import { Observable, TimeoutError, catchError, map, throwError, timeout } from 'rxjs';
import { ApiEnvelope, AuthProblem } from '../../core/auth/auth.models';
import { StockBalance, StockCountInput, StockCountResult, StockMovement, StockPage, STOCK_ID,
  STOCK_RESPONSE, STOCK_VERSION } from './inventory.models';

export class InventoryProblem extends Error {
  constructor(readonly code: string, message: string, readonly uncertain = false) {
    super(message);
    this.name = 'InventoryProblem';
  }
}

const messages: Record<string, string> = {
  VERSION_CONFLICT: 'Stock was changed in another session. Refresh and review the latest quantity.',
  IDEMPOTENCY_CONFLICT: 'This count request key has already been used with different values.',
  INVALID_REQUEST: 'Check the quantity, unit and reason. Correct the highlighted values.',
  RESOURCE_INACTIVE: 'The product or a linked catalogue record is inactive.',
  NOT_FOUND: 'This product is not available.',
  FORBIDDEN: 'Your account does not have permission to perform this action.',
  INVENTORY_STORE_UNAVAILABLE: 'Inventory is temporarily unavailable. Check the connection.',
  PASSWORD_CHANGE_REQUIRED: 'Change your password before using inventory.',
  PRECONDITION_REQUIRED: 'Refresh inventory before recording a physical count.',
};

@Injectable({ providedIn: 'root' })
export class InventoryApi {
  private readonly http = inject(HttpClient);

  balances(page = 0, search = ''): Observable<StockPage<StockBalance>> {
    let params = this.page(page);
    if (search) params = params.set('search', search);
    return this.read(this.http.get<ApiEnvelope<StockPage<StockBalance>>>('/api/v1/inventory/balances', { params }),
      value => this.stockPage(value, row => this.balance(row)));
  }

  movements(productId: string, page = 0): Observable<StockPage<StockMovement>> {
    if (!STOCK_ID.test(productId)) throw this.invalid();
    return this.read(this.http.get<ApiEnvelope<StockPage<StockMovement>>>('/api/v1/inventory/movements',
      { params: this.page(page).set('productId', productId) }),
      value => this.stockPage(value, row => this.movement(row)));
  }

  postCount(version: string, key: string, input: StockCountInput): Observable<StockCountResult> {
    if (!STOCK_VERSION.test(version) || !STOCK_ID.test(input.productId)) throw this.invalid();
    return this.read(this.http.post<ApiEnvelope<StockCountResult>>('/api/v1/inventory/adjustments', input,
      { headers: new HttpHeaders({ 'If-Match': `"${version}"`, 'Idempotency-Key': key }) }),
    result => {
      if (!result || !STOCK_ID.test(result.adjustmentId) || result.productId !== input.productId
        || !STOCK_VERSION.test(result.balanceVersion) || !this.qty(result.beforeQuantity)
        || !this.qty(result.afterQuantity) || !this.qty(result.delta)
        || typeof result.replayed !== 'boolean' || !this.date(result.postedAt)) throw this.invalid();
      return result;
    }, true);
  }

  private stockPage<T>(data: StockPage<T>, validate: (value: T) => T): StockPage<T> {
    if (!data || !Array.isArray(data.items) || !Number.isSafeInteger(data.totalElements) || data.totalElements < 0
      || !Number.isSafeInteger(data.page) || data.page < 0 || data.page > 10000
      || !Number.isSafeInteger(data.size) || data.size < 1 || data.size > 100
      || data.items.length > data.size || data.items.length > data.totalElements) throw this.invalid();
    data.items.forEach(validate);
    return data;
  }

  private balance(data: StockBalance): StockBalance {
    if (!data || !STOCK_ID.test(data.productId) || !STOCK_VERSION.test(data.version)
      || typeof data.sku !== 'string' || typeof data.name !== 'string' || typeof data.unitCode !== 'string'
      || typeof data.fractional !== 'boolean' || typeof data.active !== 'boolean'
      || typeof data.recorded !== 'boolean' || typeof data.counted !== 'boolean' || !this.qty(data.quantity)) throw this.invalid();
    return data;
  }

  private movement(data: StockMovement): StockMovement {
    if (!data || !STOCK_ID.test(data.id) || !STOCK_ID.test(data.productId)
      || !['PHYSICAL_COUNT','GOODS_RECEIPT'].includes(data.sourceType)
      || (data.sourceType === 'PHYSICAL_COUNT'
        ? !STOCK_ID.test(data.adjustmentId ?? '') || data.receiptLineId !== null
        : data.adjustmentId !== null || !STOCK_ID.test(data.receiptLineId ?? ''))
      || !this.qty(data.delta)
      || !this.qty(data.balanceAfter) || !this.date(data.occurredAt)
      || (data.reason !== null && typeof data.reason !== 'string')) throw this.invalid();
    return data;
  }

  private qty(value: unknown): boolean {
    return typeof value === 'string' && STOCK_RESPONSE.test(value);
  }
  private date(value: unknown): boolean {
    return typeof value === 'string' && /^\d{4}-\d{2}-\d{2}T/.test(value)
      && Number.isFinite(Date.parse(value));
  }
  private page(page: number): HttpParams {
    if (!Number.isInteger(page) || page < 0 || page > 10000) throw this.invalid();
    return new HttpParams().set('page', page).set('size', 20);
  }
  private invalid(): InventoryProblem {
    return new InventoryProblem('INVALID_RESPONSE', 'Inventory returned an unexpected response. Contact the administrator.');
  }
  private read<T>(request: Observable<ApiEnvelope<T>>, validate: (value: T) => T, mutation = false): Observable<T> {
    return request.pipe(timeout({ first: 15_000 }), map(envelope => {
      if (!envelope || envelope.success !== true || !('data' in envelope)) throw this.invalid();
      return validate(envelope.data);
    }), catchError(error => throwError(() => this.problem(error, mutation))));
  }
  private problem(error: unknown, mutation: boolean): InventoryProblem {
    if (error instanceof InventoryProblem && !(mutation && error.code === 'INVALID_RESPONSE')) return error;
    if (error instanceof AuthProblem) return new InventoryProblem(error.code, error.message);
    const status = error instanceof HttpErrorResponse ? error.status : 0;
    const uncertain = mutation && (status === 0 || status >= 500 || (status >= 200 && status < 300)
      || error instanceof TimeoutError || (error instanceof InventoryProblem && error.code === 'INVALID_RESPONSE'));
    if (uncertain) return new InventoryProblem('RESULT_UNCONFIRMED',
      'The count may have been posted. Do not submit again. Refresh and check the latest balance and movement history.', true);
    const code = error instanceof HttpErrorResponse && typeof error.error?.code === 'string' ? error.error.code as string : '';
    const fallback = status === 401 ? 'Your session has ended. Sign in again.'
      : status === 403 ? messages['FORBIDDEN']
      : status === 0 || status >= 500 ? 'Inventory could not be reached. Check your connection.'
      : 'The stock request was not accepted.';
    return new InventoryProblem(Object.hasOwn(messages, code) ? code : 'REQUEST_FAILED', messages[code] ?? fallback);
  }
}
