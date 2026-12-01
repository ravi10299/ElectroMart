import { type BrowserContext, type Route } from '@playwright/test';
import { installCatalogFixture } from './catalog-fixture';

type FixturePrice = { id: string; productVersion: string; retailPrice: string; wholesalePrice: string | null;
  taxBasis: 'INCLUSIVE' | 'EXCLUSIVE'; changedAt: string; reason: string; changedBy: string; changedByName: string };
type FixtureBarcode = { id: string; barcode: string; generated: boolean; active: boolean; createdAt: string; deactivatedAt: string | null };

export async function installTradeFixture(context: BrowserContext, options: { cashier?: boolean } = {}) {
  const catalogue = await installCatalogFixture(context, options);
  const product = catalogue.rows.products.find(row => row.id === '1')!;
  const prices: FixturePrice[] = [];
  const barcodes: FixtureBarcode[] = [];
  const writes: { path: string; body: Record<string, unknown>; ifMatch: string | undefined }[] = [];
  const reads: string[] = [];
  let nextId = 9_007_199_254_741_000n;
  let conflictNext = false;
  let unknownNext = false;
  let failedBarcodeReads = false;
  const bump = () => { product.version = (BigInt(product.version) + 1n).toString(); return product.version; };
  const amount = (value: string) => { const [whole, fraction = ''] = value.split('.'); return `${whole}.${fraction.padEnd(4, '0')}`; };
  const snapshot = () => {
    const current = prices[0];
    return {
      product: { ...product, categoryName: 'Lighting', brandName: 'Fixture Electric', baseUnitCode: 'PCS', baseUnitName: 'Piece',
        fractional: false, taxRateCode: 'CATALOG_TEST', taxRate: '12.3456' },
      productUnitId: '9007199254740993', version: product.version, currency: 'INR',
      currentPrice: current ? { id: current.id, productVersion: current.productVersion, retailPrice: current.retailPrice,
        wholesalePrice: current.wholesalePrice, taxBasis: current.taxBasis, changedAt: current.changedAt } : null,
    };
  };
  const seedPrices = (retailPrice = '125.3456', wholesalePrice: string | null = '110.0000',
    taxBasis: 'INCLUSIVE' | 'EXCLUSIVE' = 'EXCLUSIVE', reason = 'Initial selling prices') => {
    const revision: FixturePrice = { id: (++nextId).toString(), productVersion: bump(), retailPrice: amount(retailPrice),
      wholesalePrice: wholesalePrice === null ? null : amount(wholesalePrice), taxBasis,
      changedAt: '2026-12-01T12:00:00Z', reason, changedBy: '1', changedByName: 'Shop administrator' };
    prices.unshift(revision);
    return revision;
  };
  const seedBarcode = (barcode = '000AbC-LED/23', generated = false) => {
    const record: FixtureBarcode = { id: (++nextId).toString(), barcode, generated, active: true,
      createdAt: '2026-12-01T12:00:00Z', deactivatedAt: null };
    barcodes.unshift(record);
    bump();
    return record;
  };
  const response = (route: Route, status: number, data: unknown, code?: string) => route.fulfill({ status,
    contentType: 'application/json', headers: { 'Cache-Control': 'no-store', ETag: `"${product.version}"` },
    body: JSON.stringify(code ? { success: false, code, message: 'Fixture rejection.', errors: [], correlationId: 'fixture' }
      : { success: true, data, message: 'Fixture trade response.', timestamp: '2026-12-01T12:00:00Z' }),
  });
  const pageData = <T>(items: T[], url: URL) => {
    const page = Number(url.searchParams.get('page') ?? 0);
    const size = Number(url.searchParams.get('size') ?? 20);
    return { items: items.slice(page * size, (page + 1) * size), page, size, totalElements: items.length, version: product.version };
  };
  await context.route(/\/api\/v1\/(?:products\/[0-9]+\/(?:selling-details|prices(?:\/history)?|barcodes(?:\/[0-9]+\/deactivate)?)|barcodes\/lookup)(?:\?|$)/,
    async route => {
      const request = route.request();
      const url = new URL(request.url());
      const path = url.pathname;
      const method = request.method();
      const headers = await request.allHeaders();
      if (!(headers['authorization'] ?? '').startsWith('Bearer ')) return response(route, 401, null, 'UNAUTHENTICATED');
      if (method === 'GET') reads.push(path);
      if (path === '/api/v1/barcodes/lookup') {
        const code = barcodes.find(item => item.active && item.barcode === url.searchParams.get('barcode'));
        return code && product.active ? response(route, 200, { barcode: code, sellingDetails: snapshot() })
          : response(route, 404, null, 'NOT_FOUND');
      }
      if (!path.startsWith('/api/v1/products/1/')) return response(route, 404, null, 'NOT_FOUND');
      if (options.cashier && !product.active) return response(route, 404, null, 'NOT_FOUND');
      if (method === 'GET' && path.endsWith('/selling-details')) return response(route, 200, snapshot());
      if (method === 'GET' && path.endsWith('/history')) return options.cashier ? response(route, 403, null, 'FORBIDDEN')
        : response(route, 200, pageData(prices, url));
      if (method === 'GET' && path.endsWith('/barcodes')) {
        if (failedBarcodeReads) return response(route, 503, null, 'TRADE_STORE_UNAVAILABLE');
        const active = options.cashier ? 'true' : url.searchParams.get('active');
        if (options.cashier && url.searchParams.get('active') === 'false') return response(route, 403, null, 'FORBIDDEN');
        return response(route, 200, pageData(barcodes.filter(item => active === null || item.active === (active === 'true')), url));
      }
      if (options.cashier) return response(route, 403, null, 'FORBIDDEN');
      const body = request.postDataJSON() as Record<string, unknown>;
      writes.push({ path, body, ifMatch: headers['if-match'] });
      if (!headers['if-match']) return response(route, 428, null, 'PRECONDITION_REQUIRED');
      if (conflictNext) {
        conflictNext = false;
        seedPrices('250.4321', null, 'INCLUSIVE', 'Changed by another editor');
      }
      if (headers['if-match'] !== `"${product.version}"`) return response(route, 409, null, 'VERSION_CONFLICT');
      if (!path.endsWith('/deactivate') && !product.active) return response(route, 409, null, 'RESOURCE_INACTIVE');
      let data: unknown;
      if (path.endsWith('/prices') && method === 'PUT') {
        seedPrices(body['retailPrice'] as string, body['wholesalePrice'] as string | null,
          body['taxBasis'] as 'INCLUSIVE' | 'EXCLUSIVE', body['reason'] as string);
        data = snapshot();
      } else if (path.endsWith('/barcodes') && method === 'POST') {
        const generated = body['mode'] === 'GENERATE';
        const code = generated ? `EM${(nextId + 1n).toString(16).toUpperCase().padStart(32, '0')}` : body['barcode'] as string;
        if (barcodes.some(item => item.barcode === code)) return response(route, 409, null, 'DUPLICATE_BARCODE');
        data = { version: '', barcode: seedBarcode(code, generated) };
        (data as { version: string }).version = product.version;
      } else if (path.endsWith('/deactivate') && method === 'POST') {
        const id = path.split('/').at(-2);
        const code = barcodes.find(item => item.id === id);
        if (!code) return response(route, 404, null, 'NOT_FOUND');
        if (code.active) { code.active = false; code.deactivatedAt = '2026-12-01T13:00:00Z'; bump(); }
        data = { version: product.version, barcode: code };
      } else return response(route, 400, null, 'INVALID_REQUEST');
      if (unknownNext) { unknownNext = false; return route.abort('failed'); }
      return response(route, 200, data);
    });
  return { writes, reads, prices, barcodes, product, seedPrices, seedBarcode,
    conflictNextWrite: () => { conflictNext = true; },
    makeNextWriteUnconfirmed: () => { unknownNext = true; },
    failBarcodeReads: (fail: boolean) => { failedBarcodeReads = fail; },
  };
}
