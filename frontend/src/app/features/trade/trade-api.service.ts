import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpErrorResponse, HttpHeaders, HttpParams } from '@angular/common/http';
import { Observable, TimeoutError, catchError, map, throwError, timeout } from 'rxjs';
import { AuthProblem } from '../../core/auth';
import { ApiEnvelope } from '../../core/auth/auth.models';
import { BarcodeInput, BarcodeLookup, BarcodeMutation, BarcodeRecord, PriceInput, PriceRevision,
  PriceSnapshot, SellingDetails, TradePage } from './trade.models';
import { BARCODE_PATTERN, MONEY_RESPONSE_PATTERN, isDecimalId } from './trade-validation';

export class TradeProblem extends Error {
  constructor(readonly code: string, message: string, readonly uncertain = false) {
    super(message);
    this.name = 'TradeProblem';
  }
}

const ERROR_MESSAGES: Record<string, string> = {
  INVALID_REQUEST: 'Check the entered details. Some values are not accepted.',
  VALIDATION_ERROR: 'Check the entered details. Some values are not accepted.',
  PRECONDITION_REQUIRED: 'Reload the latest product details before saving.',
  VERSION_CONFLICT: 'Someone updated this product. Reload the latest details before saving again.',
  DUPLICATE_BARCODE: 'This barcode has already been assigned, including inactive codes. Use a different code.',
  RESOURCE_INACTIVE: 'This product is inactive. Prices and new barcodes cannot be changed.',
  INVALID_REFERENCE: 'A category, brand, unit or tax rate used by this product is inactive or unavailable.',
  NOT_FOUND: 'No matching active barcode or available product was found.',
  FORBIDDEN: 'Your account does not have permission to perform this action.',
  PASSWORD_CHANGE_REQUIRED: 'Change your password before opening the catalogue.',
  RATE_LIMITED: 'Too many requests. Wait a moment before trying again.',
  TRADE_STORE_UNAVAILABLE: 'Prices and barcodes are temporarily unavailable. Try again when the connection is restored.',
};

/** Exact strings cross this boundary unchanged. Mutations are always sent once. */
@Injectable({ providedIn: 'root' })
export class TradeApi {
  private readonly http = inject(HttpClient);

  details(id: string): Observable<SellingDetails> {
    return this.read(this.http.get<ApiEnvelope<SellingDetails>>(`${this.productUrl(id)}/selling-details`),
      value => this.sellingDetails(value));
  }

  setPrices(id: string, version: string, input: PriceInput): Observable<SellingDetails> {
    return this.read(this.http.put<ApiEnvelope<SellingDetails>>(`${this.productUrl(id)}/prices`, input,
      { headers: this.versionHeader(version) }), value => this.sellingDetails(value), true);
  }

  history(id: string, page = 0, size = 20): Observable<TradePage<PriceRevision>> {
    return this.read(this.http.get<ApiEnvelope<TradePage<PriceRevision>>>(`${this.productUrl(id)}/prices/history`,
      { params: this.pageParams(page, size) }), value => this.page(value, item => this.revision(item)));
  }

  barcodes(id: string, page = 0, size = 20, active?: boolean): Observable<TradePage<BarcodeRecord>> {
    let params = this.pageParams(page, size);
    if (active !== undefined) params = params.set('active', active);
    return this.read(this.http.get<ApiEnvelope<TradePage<BarcodeRecord>>>(`${this.productUrl(id)}/barcodes`, { params }),
      value => this.page(value, item => this.barcodeRecord(item)));
  }

  assignBarcode(id: string, version: string, input: BarcodeInput): Observable<BarcodeMutation> {
    return this.read(this.http.post<ApiEnvelope<BarcodeMutation>>(`${this.productUrl(id)}/barcodes`, input,
      { headers: this.versionHeader(version) }), value => this.barcodeMutation(value), true);
  }

  deactivateBarcode(id: string, barcodeId: string, version: string, reason: string): Observable<BarcodeMutation> {
    if (!isDecimalId(barcodeId)) throw this.invalidResponse();
    return this.read(this.http.post<ApiEnvelope<BarcodeMutation>>(`${this.productUrl(id)}/barcodes/${barcodeId}/deactivate`,
      { reason }, { headers: this.versionHeader(version) }), value => this.barcodeMutation(value), true);
  }

  lookup(barcode: string): Observable<BarcodeLookup> {
    return this.read(this.http.get<ApiEnvelope<BarcodeLookup>>('/api/v1/barcodes/lookup',
      { params: new HttpParams().set('barcode', barcode) }), value => {
      if (!value || !value.barcode || !value.sellingDetails) throw this.invalidResponse();
      this.barcodeRecord(value.barcode);
      this.sellingDetails(value.sellingDetails);
      if (!value.barcode.active || !value.sellingDetails.product.active) throw this.invalidResponse();
      return value;
    });
  }

  private read<T>(request: Observable<ApiEnvelope<T>>, validate: (value: T) => T, mutation = false): Observable<T> {
    return request.pipe(timeout({ first: 15_000 }), map(response => {
      if (!response || response.success !== true || !('data' in response)) throw this.invalidResponse();
      return validate(response.data);
    }), catchError(error => throwError(() => this.problem(error, mutation))));
  }

  private sellingDetails(value: SellingDetails): SellingDetails {
    const product = value?.product;
    if (!value || !product || !isDecimalId(value.productUnitId) || !isDecimalId(value.version, true)
      || value.currency !== 'INR' || !isDecimalId(product.id) || product.version !== value.version
      || typeof product.active !== 'boolean' || typeof product.name !== 'string' || typeof product.sku !== 'string'
      || !isDecimalId(product.baseUnitId) || typeof product.baseUnitCode !== 'string' || typeof product.baseUnitName !== 'string'
      || typeof product.fractional !== 'boolean' || typeof product.categoryName !== 'string'
      || (product.brandName !== null && typeof product.brandName !== 'string')
      || typeof product.taxRate !== 'string' || typeof product.taxRateCode !== 'string'
      || !Object.hasOwn(value, 'currentPrice')) throw this.invalidResponse();
    if (value.currentPrice !== null) this.price(value.currentPrice);
    return value;
  }

  private price<T extends PriceSnapshot>(value: T): T {
    if (!value || !isDecimalId(value.id) || !isDecimalId(value.productVersion, true)
      || typeof value.retailPrice !== 'string' || !MONEY_RESPONSE_PATTERN.test(value.retailPrice)
      || (value.wholesalePrice !== null && (typeof value.wholesalePrice !== 'string' || !MONEY_RESPONSE_PATTERN.test(value.wholesalePrice)))
      || !['INCLUSIVE', 'EXCLUSIVE'].includes(value.taxBasis) || !this.utcTimestamp(value.changedAt)) throw this.invalidResponse();
    return value;
  }

  private revision(value: PriceRevision): PriceRevision {
    this.price(value);
    if (!isDecimalId(value.changedBy) || typeof value.changedByName !== 'string' || typeof value.reason !== 'string') throw this.invalidResponse();
    return value;
  }

  private barcodeRecord(value: BarcodeRecord): BarcodeRecord {
    if (!value || !isDecimalId(value.id) || typeof value.barcode !== 'string' || !BARCODE_PATTERN.test(value.barcode)
      || typeof value.generated !== 'boolean' || typeof value.active !== 'boolean' || !this.utcTimestamp(value.createdAt)
      || (value.active ? value.deactivatedAt !== null : !this.utcTimestamp(value.deactivatedAt))) throw this.invalidResponse();
    return value;
  }

  private barcodeMutation(value: BarcodeMutation): BarcodeMutation {
    if (!value || !isDecimalId(value.version, true)) throw this.invalidResponse();
    this.barcodeRecord(value.barcode);
    return value;
  }

  private page<T>(value: TradePage<T>, validate: (item: T) => T): TradePage<T> {
    if (!value || !Array.isArray(value.items) || !isDecimalId(value.version, true)
      || !Number.isSafeInteger(value.page) || value.page < 0 || value.page > 10000
      || !Number.isSafeInteger(value.size) || value.size < 1 || value.size > 100
      || !Number.isSafeInteger(value.totalElements) || value.totalElements < 0
      || value.items.length > value.size || value.items.length > value.totalElements) throw this.invalidResponse();
    value.items.forEach(validate);
    return value;
  }

  private utcTimestamp(value: unknown): value is string {
    return typeof value === 'string' && /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d{1,9})?Z$(?![\s\S])/.test(value)
      && Number.isFinite(Date.parse(value));
  }

  private productUrl(id: string): string {
    if (!isDecimalId(id)) throw this.invalidResponse();
    return `/api/v1/products/${id}`;
  }

  private versionHeader(version: string): HttpHeaders {
    if (!isDecimalId(version, true)) throw this.invalidResponse();
    return new HttpHeaders({ 'If-Match': `"${version}"` });
  }

  private pageParams(page: number, size: number): HttpParams {
    if (!Number.isInteger(page) || page < 0 || page > 10000 || !Number.isInteger(size) || size < 1 || size > 100) throw this.invalidResponse();
    return new HttpParams().set('page', page).set('size', size);
  }

  private invalidResponse(): TradeProblem {
    return new TradeProblem('INVALID_RESPONSE', 'Prices or barcodes returned an unexpected response. Contact your administrator.');
  }

  private problem(error: unknown, mutation: boolean): TradeProblem {
    if (error instanceof TradeProblem && !(mutation && error.code === 'INVALID_RESPONSE')) return error;
    if (error instanceof AuthProblem) return new TradeProblem(error.code, error.message);
    const status = error instanceof HttpErrorResponse ? error.status : 0;
    if (mutation && (status === 0 || status >= 500 || (status >= 200 && status < 300)
      || error instanceof TimeoutError || (error instanceof TradeProblem && error.code === 'INVALID_RESPONSE'))) {
      return new TradeProblem('RESULT_UNCONFIRMED',
        'The result could not be confirmed. Close this form and check the latest prices or barcode list before trying again.', true);
    }
    const code = error instanceof HttpErrorResponse && typeof error.error?.code === 'string' ? error.error.code as string : '';
    const fallback = status === 401 ? 'Your session has ended. Sign in again.'
      : status === 403 ? ERROR_MESSAGES['FORBIDDEN']
      : status === 404 ? ERROR_MESSAGES['NOT_FOUND']
      : status === 0 || status >= 500 ? 'Prices and barcodes could not be reached. Check your connection and try again.'
      : 'The request could not be completed. Check the entered details and try again.';
    return new TradeProblem(Object.hasOwn(ERROR_MESSAGES, code) ? code : 'REQUEST_FAILED', ERROR_MESSAGES[code] ?? fallback);
  }
}
