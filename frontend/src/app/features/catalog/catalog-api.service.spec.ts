import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { firstValueFrom } from 'rxjs';
import { CatalogApi } from './catalog-api.service';

const envelope = <T>(data: T) => ({ success: true, data, message: 'Fixture', timestamp: '2026-11-30T12:00:00Z' });

describe('Catalogue transport contract', () => {
  let api: CatalogApi;
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    api = TestBed.inject(CatalogApi);
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('preserves int64 IDs and versions beyond JavaScript safe integers in the URL and quoted precondition', async () => {
    const result = firstValueFrom(api.update('categories', '9007199254740993', '9007199254740995', { name: 'Wire' }));
    const request = http.expectOne('/api/v1/categories/9007199254740993');
    expect(request.request.headers.get('If-Match')).toBe('"9007199254740995"');
    expect(request.request.body).toEqual({ name: 'Wire' });
    request.flush(envelope({ id: '9007199254740993', name: 'Wire', active: true, version: '9007199254740996' }));
    expect((await result).id).toBe('9007199254740993');
  });

  it('sends decimal tax values without converting them to floating point', async () => {
    const result = firstValueFrom(api.create('tax-rates', { code: 'TEST', rate: '12.3456', effectiveFrom: '2026-11-30', effectiveTo: null }));
    const request = http.expectOne('/api/v1/tax-rates');
    expect(request.request.body.rate).toBe('12.3456');
    request.flush(envelope({ id: '1', version: '0', active: true, code: 'TEST', rate: '12.3456', effectiveFrom: '2026-11-30', effectiveTo: null }));
    expect((await result).rate).toBe('12.3456');
  });

  it('does not replay an uncertain create and does not reflect an arbitrary server error', async () => {
    const result = firstValueFrom(api.create('categories', { name: 'Wire' })).catch((error: unknown) => error);
    http.expectOne('/api/v1/categories').error(new ProgressEvent('network'));
    expect(await result).toMatchObject({ code: 'RESULT_UNCONFIRMED', uncertain: true });
    http.expectNone('/api/v1/categories');

    const failed = firstValueFrom(api.get('categories', '1')).catch((error: unknown) => error);
    http.expectOne('/api/v1/categories/1').flush({ code: 'INTERNAL', message: 'private server detail' }, { status: 500, statusText: 'Failure' });
    expect(await failed).not.toHaveProperty('message', 'private server detail');
  });

  it('requires explicit conflict recovery instead of retrying stale writes', async () => {
    const result = firstValueFrom(api.deactivate('products', '7', '2')).catch((error: unknown) => error);
    const request = http.expectOne('/api/v1/products/7/deactivate');
    expect(request.request.headers.get('If-Match')).toBe('"2"');
    request.flush({ code: 'VERSION_CONFLICT' }, { status: 409, statusText: 'Conflict' });
    expect(await result).toMatchObject({ code: 'VERSION_CONFLICT', uncertain: false });
    http.expectNone('/api/v1/products/7/deactivate');
  });

  it('treats malformed successful writes as unconfirmed and never replays them', async () => {
    const result = firstValueFrom(api.create('categories', { name: 'Wire' })).catch((error: unknown) => error);
    http.expectOne('/api/v1/categories').flush(envelope({ id: 123, version: '0', active: true, name: 'Wire' }));
    expect(await result).toMatchObject({ code: 'RESULT_UNCONFIRMED', uncertain: true });
    http.expectNone('/api/v1/categories');
  });

  it('keeps pagination, search and active-only filters in the server request', async () => {
    const result = firstValueFrom(api.list('products', { page: 2, size: 20, search: 'wire & cable', active: true }));
    const request = http.expectOne(request => request.url === '/api/v1/products');
    expect(request.request.params.get('page')).toBe('2');
    expect(request.request.params.get('search')).toBe('wire & cable');
    expect(request.request.params.get('active')).toBe('true');
    request.flush(envelope({ items: [], page: 2, size: 20, totalElements: 0 }));
    await result;
  });

  it('rejects unsafe numeric response IDs instead of silently rounding them', async () => {
    const result = firstValueFrom(api.get('categories', '1')).catch((error: unknown) => error);
    http.expectOne('/api/v1/categories/1').flush(envelope({ id: 9007199254740992, version: '0', active: true, name: 'Wire' }));
    expect(await result).toMatchObject({ code: 'INVALID_RESPONSE' });
  });
});
