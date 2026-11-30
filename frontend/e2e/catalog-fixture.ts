import { expect, type BrowserContext, type Page, type Route } from '@playwright/test';
import { installAuthFixture } from './auth-fixture';

type Kind = 'products' | 'categories' | 'brands' | 'units' | 'tax-rates';
type Row = Record<string, unknown> & { id: string; version: string; active: boolean };
export const CATALOG_READ_PERMISSIONS = ['products', 'categories', 'brands', 'units', 'tax-rates'].map(kind => `${kind}:read`);
export const CATALOG_WRITE_PERMISSIONS = ['products', 'categories', 'brands', 'units', 'tax-rates'].map(kind => `${kind}:write`);

export async function installCatalogFixture(context: BrowserContext, options: { cashier?: boolean } = {}) {
  const auth = await installAuthFixture(context, {
    role: options.cashier ? 'CASHIER' : 'ADMIN',
    permissions: [...CATALOG_READ_PERMISSIONS, ...(options.cashier ? [] : CATALOG_WRITE_PERMISSIONS)],
  });
  await auth.seedSession();
  let nextId = 9_007_199_254_741_000n;
  let nextProductConflict = false;
  let nextCreateUnknown = false;
  const writes: { method: string; kind: Kind; body: Record<string, unknown>; ifMatch: string | undefined }[] = [];
  const rows: Record<Kind, Row[]> = {
    categories: [{ id: '1', version: '0', active: true, name: 'Lighting' }],
    brands: [{ id: '1', version: '0', active: true, name: 'Fixture Electric' }],
    units: [{ id: '1', version: '0', active: true, code: 'PCS', name: 'Piece', fractional: false }],
    'tax-rates': [{ id: '1', version: '0', active: true, code: 'CATALOG_TEST', rate: '12.3456', effectiveFrom: '2026-01-01', effectiveTo: null }],
    products: [
      { id: '1', version: '0', active: true, sku: 'LED-BASIC', name: 'LED bulb', categoryId: '1', brandId: '1', baseUnitId: '1', taxRateId: '1', hsn: '9405', warrantyMonths: 12 },
      { id: '2', version: '0', active: false, sku: 'LED-OLD', name: 'Archived bulb', categoryId: '1', brandId: null, baseUnitId: '1', taxRateId: '1', hsn: '', warrantyMonths: 0 },
    ],
  };
  const relation: Partial<Record<Kind, string>> = { categories: 'categoryId', brands: 'brandId', units: 'baseUnitId', 'tax-rates': 'taxRateId' };
  const expanded = (kind: Kind, row: Row): Row => {
    if (kind !== 'products') return { ...row };
    const category = rows.categories.find(candidate => candidate.id === row['categoryId'])!;
    const brand = rows.brands.find(candidate => candidate.id === row['brandId']);
    const unit = rows.units.find(candidate => candidate.id === row['baseUnitId'])!;
    const tax = rows['tax-rates'].find(candidate => candidate.id === row['taxRateId'])!;
    return { ...row, categoryName: category['name'], brandName: brand?.['name'] ?? null,
      baseUnitCode: unit['code'], baseUnitName: unit['name'], fractional: unit['fractional'], taxRateCode: tax['code'], taxRate: tax['rate'] };
  };
  const response = (route: Route, status: number, data: unknown, code?: string) => route.fulfill({
    status, contentType: 'application/json', headers: { 'Cache-Control': 'no-store' },
    body: JSON.stringify(code ? { success: false, code, message: 'Fixture rejection.', errors: [], correlationId: 'fixture' }
      : { success: true, data, message: 'Fixture catalogue response.', timestamp: new Date().toISOString() }),
  });

  await context.route(/\/api\/v1\/(?:products|categories|brands|units|tax-rates)(?:\/|\?|$)/, async route => {
    const request = route.request();
    const url = new URL(request.url());
    const segments = url.pathname.split('/').filter(Boolean);
    const kind = segments[2] as Kind;
    const id = segments[3];
    const deactivate = segments[4] === 'deactivate';
    const method = request.method();
    const headers = await request.allHeaders();
    if (!(headers['authorization'] ?? '').startsWith('Bearer ')) return response(route, 401, null, 'UNAUTHENTICATED');
    if (method === 'GET' && !id) {
      if (options.cashier && url.searchParams.get('active') === 'false') return response(route, 403, null, 'FORBIDDEN');
      const search = (url.searchParams.get('search') ?? '').toLowerCase();
      const active = options.cashier ? 'true' : url.searchParams.get('active');
      const found = rows[kind].filter(row => (active === null || row.active === (active === 'true'))
        && `${row['name'] ?? ''} ${row['sku'] ?? ''} ${row['code'] ?? ''}`.toLowerCase().includes(search))
        .sort((left, right) => BigInt(left.id) > BigInt(right.id) ? -1 : 1);
      const page = Number(url.searchParams.get('page') ?? 0);
      const size = Number(url.searchParams.get('size') ?? 20);
      return response(route, 200, { items: found.slice(page * size, (page + 1) * size).map(row => expanded(kind, row)), page, size, totalElements: found.length });
    }
    const current = id ? rows[kind].find(row => row.id === id) : undefined;
    if (id && (!current || (options.cashier && !current.active))) return response(route, 404, null, 'NOT_FOUND');
    if (method === 'GET' && current) return response(route, 200, expanded(kind, current));
    if (options.cashier) return response(route, 403, null, 'FORBIDDEN');
    const body = request.postDataJSON() as Record<string, unknown>;
    writes.push({ method, kind, body, ifMatch: headers['if-match'] });
    if (current) {
      if (!headers['if-match']) return response(route, 428, null, 'PRECONDITION_REQUIRED');
      if (kind === 'products' && method === 'PUT' && nextProductConflict) {
        nextProductConflict = false;
        current.version = (BigInt(current.version) + 1n).toString();
        current['name'] = 'LED bulb updated elsewhere';
      }
      if (headers['if-match'] !== `"${current.version}"`) return response(route, 409, null, 'VERSION_CONFLICT');
      if (!current.active) return response(route, 409, null, 'RESOURCE_INACTIVE');
      if (deactivate) {
        const field = relation[kind];
        if (field && rows.products.some(product => product.active && product[field] === current.id)) return response(route, 409, null, 'REFERENCED_RECORD');
        current.active = false;
      } else {
        if (kind === 'products' && body['baseUnitId'] !== current['baseUnitId']) return response(route, 409, null, 'BASE_UNIT_IMMUTABLE');
        const field = relation[kind];
        if (field && rows.products.some(product => product[field] === current.id)) {
          if ((kind === 'units' && (body['code'] !== current['code'] || body['fractional'] !== current['fractional']))
            || (kind === 'tax-rates' && ['code', 'rate', 'effectiveFrom', 'effectiveTo'].some(key => body[key] !== current[key]))) {
            return response(route, 409, null, 'REFERENCED_RECORD');
          }
        }
        Object.assign(current, body);
      }
      current.version = (BigInt(current.version) + 1n).toString();
      return response(route, 200, expanded(kind, current));
    }
    const unique = kind === 'products' ? 'sku' : kind === 'categories' || kind === 'brands' ? 'name' : 'code';
    if (rows[kind].some(row => String(row[unique]).toLowerCase() === String(body[unique]).toLowerCase()
      && (kind !== 'tax-rates' || row['effectiveFrom'] === body['effectiveFrom']))) {
      return response(route, 409, null, kind === 'products' ? 'DUPLICATE_SKU' : unique === 'name' ? 'DUPLICATE_NAME' : 'DUPLICATE_CODE');
    }
    const created: Row = { ...body, id: (++nextId).toString(), version: '0', active: true };
    if (kind === 'tax-rates') {
      const [whole, fraction = ''] = String(body['rate']).split('.');
      created['rate'] = `${whole}.${fraction.padEnd(4, '0')}`;
    }
    rows[kind].push(created);
    if (kind === 'products' && nextCreateUnknown) { nextCreateUnknown = false; return route.abort('failed'); }
    return response(route, 200, expanded(kind, created));
  });

  return { writes, rows,
    conflictNextProductUpdate: () => { nextProductConflict = true; },
    makeNextCreateUnconfirmed: () => { nextCreateUnknown = true; },
  };
}

export async function selectReference(page: Page, label: string, search: string, choice: string) {
  const input = page.getByRole('combobox', { name: label, exact: true });
  await input.fill(search);
  await page.getByRole('option', { name: choice, exact: true }).click();
}

export async function fillProduct(page: Page, values: {
  sku?: string; name?: string; category?: string; brand?: string; unit?: string; tax?: string;
} = {}) {
  await page.getByLabel('SKU', { exact: true }).fill(values.sku ?? 'LED-CATALOG-NEW');
  await page.getByLabel('Product name', { exact: true }).fill(values.name ?? 'New catalogue bulb');
  await selectReference(page, 'Category', values.category ?? 'Lighting', values.category ?? 'Lighting');
  if (values.brand !== '') await selectReference(page, 'Brand (optional)', values.brand ?? 'Fixture Electric', values.brand ?? 'Fixture Electric');
  await selectReference(page, 'Base unit', values.unit ?? 'PCS', values.unit ? values.unit : 'Piece (PCS)');
  await selectReference(page, 'Tax rate', values.tax ?? 'CATALOG_TEST', values.tax ?? 'CATALOG_TEST · 12.3456% · 2026-01-01 onward');
  await page.getByLabel('HSN (optional)', { exact: true }).fill('9405');
  await page.getByLabel('Warranty (months)', { exact: true }).fill('12');
}

export async function expectNoPageOverflow(page: Page) {
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
}
