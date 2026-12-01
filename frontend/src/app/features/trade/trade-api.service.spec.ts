import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { firstValueFrom } from 'rxjs';
import { TradeApi } from './trade-api.service';
import { BarcodeRecord, SellingDetails } from './trade.models';

const envelope = <T>(data: T) => ({ success: true, data, message: 'Fixture', timestamp: '2026-12-01T12:00:00Z' });
const details: SellingDetails = {
  product: { id: '9007199254740993', version: '9007199254740995', active: true, sku: 'LED-1', name: 'LED bulb',
    categoryId: '1', categoryName: 'Lighting', brandId: null, brandName: null, baseUnitId: '1', baseUnitCode: 'PCS',
    baseUnitName: 'Piece', fractional: false, taxRateId: '1', taxRateCode: 'TEST', taxRate: '12.3456', hsn: '', warrantyMonths: 0 },
  productUnitId: '9007199254740994', version: '9007199254740995', currency: 'INR', currentPrice: null,
};
const code: BarcodeRecord = { id: '9007199254740996', barcode: '000AbC/123', generated: false, active: true,
  createdAt: '2026-12-01T12:00:00Z', deactivatedAt: null };

describe('Pricing and barcode transport contract', () => {
  let api: TradeApi;
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    api = TestBed.inject(TradeApi);
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('keeps no configured price distinct from zero and large IDs exact', async () => {
    const result = firstValueFrom(api.details(details.product.id));
    http.expectOne(`/api/v1/products/${details.product.id}/selling-details`).flush(envelope(details));
    expect(await result).toEqual(details);
  });

  it('sends exact amounts, explicit null wholesale and the quoted shared product version', async () => {
    const input = { retailPrice: '999999999999999.9999', wholesalePrice: null, taxBasis: 'EXCLUSIVE' as const, reason: 'Boundary value' };
    const result = firstValueFrom(api.setPrices(details.product.id, details.version, input));
    const request = http.expectOne(`/api/v1/products/${details.product.id}/prices`);
    expect(request.request.method).toBe('PUT');
    expect(request.request.body).toEqual(input);
    expect(request.request.headers.get('If-Match')).toBe('"9007199254740995"');
    const next = { ...details, version: '9007199254740996', product: { ...details.product, version: '9007199254740996' },
      currentPrice: { id: '1', productVersion: '9007199254740996', retailPrice: input.retailPrice, wholesalePrice: null,
        taxBasis: 'EXCLUSIVE', changedAt: '2026-12-01T12:00:00Z' } };
    request.flush(envelope(next));
    expect((await result).currentPrice?.retailPrice).toBe(input.retailPrice);
  });

  it('preserves exact barcode query and assignment payloads', async () => {
    const lookup = firstValueFrom(api.lookup(code.barcode));
    const request = http.expectOne(request => request.url === '/api/v1/barcodes/lookup');
    expect(request.request.params.keys()).toEqual(['barcode']);
    expect(request.request.params.get('barcode')).toBe('000AbC/123');
    request.flush(envelope({ barcode: code, sellingDetails: details }));
    expect((await lookup).barcode.barcode).toBe(code.barcode);
    const assigned = firstValueFrom(api.assignBarcode(details.product.id, details.version, { mode: 'GENERATE', barcode: null }));
    const mutation = http.expectOne(`/api/v1/products/${details.product.id}/barcodes`);
    expect(mutation.request.body).toEqual({ mode: 'GENERATE', barcode: null });
    mutation.flush(envelope({ version: '9007199254740996', barcode: code }));
    await assigned;
  });

  it('uses bounded server pagination and active filtering', async () => {
    const result = firstValueFrom(api.barcodes(details.product.id, 2, 20, true));
    const request = http.expectOne(request => request.url === `/api/v1/products/${details.product.id}/barcodes`);
    expect(request.request.params.get('page')).toBe('2');
    expect(request.request.params.get('size')).toBe('20');
    expect(request.request.params.get('active')).toBe('true');
    request.flush(envelope({ items: [], page: 2, size: 20, totalElements: 0, version: details.version }));
    await result;
    expect(() => api.history(details.product.id, 10001)).toThrow();
    http.expectNone(request => request.url.endsWith('/history'));
  });

  it('sends barcode deactivation once and requires explicit conflict recovery', async () => {
    const result = firstValueFrom(api.deactivateBarcode(details.product.id, code.id, details.version, 'Old packaging')).catch(error => error);
    const request = http.expectOne(`/api/v1/products/${details.product.id}/barcodes/${code.id}/deactivate`);
    expect(request.request.body).toEqual({ reason: 'Old packaging' });
    expect(request.request.headers.get('If-Match')).toBe(`"${details.version}"`);
    request.flush({ code: 'VERSION_CONFLICT' }, { status: 409, statusText: 'Conflict' });
    expect(await result).toMatchObject({ code: 'VERSION_CONFLICT', uncertain: false });
    http.expectNone(request => request.url.endsWith('/deactivate'));
  });

  it('treats network and malformed-success mutations as unconfirmed without replay', async () => {
    const network = firstValueFrom(api.assignBarcode('1', '0', { mode: 'MANUAL', barcode: '0001' })).catch(error => error);
    http.expectOne('/api/v1/products/1/barcodes').error(new ProgressEvent('network'));
    expect(await network).toMatchObject({ code: 'RESULT_UNCONFIRMED', uncertain: true });
    http.expectNone('/api/v1/products/1/barcodes');
    const malformed = firstValueFrom(api.assignBarcode('1', '0', { mode: 'MANUAL', barcode: '0002' })).catch(error => error);
    http.expectOne('/api/v1/products/1/barcodes').flush(envelope({ version: 1, barcode: code }));
    expect(await malformed).toMatchObject({ code: 'RESULT_UNCONFIRMED', uncertain: true });
    http.expectNone('/api/v1/products/1/barcodes');
  });

  it('rejects numeric amounts, unsafe IDs and incoherent product versions', async () => {
    for (const bad of [
      { ...details, productUnitId: 9007199254740992 },
      { ...details, version: '1' },
      { ...details, currentPrice: { id: '1', productVersion: '1', retailPrice: 12.3, wholesalePrice: null,
        taxBasis: 'INCLUSIVE', changedAt: '2026-12-01T12:00:00Z' } },
    ]) {
      const result = firstValueFrom(api.details('1')).catch(error => error);
      http.expectOne('/api/v1/products/1/selling-details').flush(envelope(bad));
      expect(await result).toMatchObject({ code: 'INVALID_RESPONSE' });
    }
  });

  it('does not reflect raw database or server error details', async () => {
    const result = firstValueFrom(api.lookup('0001')).catch(error => error);
    http.expectOne(request => request.url === '/api/v1/barcodes/lookup').flush(
      { code: 'INTERNAL', message: 'private database detail' }, { status: 500, statusText: 'Failure' });
    expect(await result).not.toHaveProperty('message', 'private database detail');
    const duplicate = firstValueFrom(api.assignBarcode('1', '0', { mode: 'MANUAL', barcode: '0001' })).catch(error => error);
    http.expectOne('/api/v1/products/1/barcodes').flush({ code: 'DUPLICATE_BARCODE' }, { status: 409, statusText: 'Conflict' });
    expect(await duplicate).toMatchObject({ code: 'DUPLICATE_BARCODE', uncertain: false });
  });
});
