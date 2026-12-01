import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { ActivatedRoute, convertToParamMap } from '@angular/router';
import { MatDialog } from '@angular/material/dialog';
import { BehaviorSubject, Subject, of } from 'rxjs';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { AuthService } from '../../core/auth';
import { TradeApi } from './trade-api.service';
import { ProductTradeComponent } from './product-trade.component';
import { SellingDetails, TradeEditorResult } from './trade.models';

function details(id: string): SellingDetails {
  return { product: { id, version: '0', active: true, sku: `SKU-${id}`, name: `Product ${id}`,
    categoryId: '1', categoryName: 'Lighting', brandId: null, brandName: null, baseUnitId: '1', baseUnitCode: 'PCS',
    baseUnitName: 'Piece', fractional: false, taxRateId: '1', taxRateCode: 'TEST', taxRate: '12.3456', hsn: '', warrantyMonths: 0 },
  productUnitId: id, version: '0', currency: 'INR', currentPrice: null };
}

describe('Product trade editor navigation', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('does not let an old product request clear a newer open dialog or busy state', async () => {
    const route = new BehaviorSubject(convertToParamMap({ id: '1' }));
    const oldRequest = new Subject<SellingDetails>();
    const closed = new Subject<TradeEditorResult | undefined>();
    const dialog = { close: vi.fn(() => closed.next(undefined)), afterClosed: () => closed };
    const open = vi.fn(() => dialog);
    let firstReads = 0;
    const api = {
      details: vi.fn((id: string) => id === '1' && ++firstReads > 1 ? oldRequest : of(details(id))),
      barcodes: () => of({ items: [], page: 0, size: 20, totalElements: 0, version: '0' }),
      history: () => of({ items: [], page: 0, size: 20, totalElements: 0, version: '0' }),
    };
    TestBed.configureTestingModule({ providers: [
      { provide: ActivatedRoute, useValue: { paramMap: route } },
      { provide: TradeApi, useValue: api }, { provide: MatDialog, useValue: { open } },
      { provide: AuthService, useValue: { user: signal({ role: 'ADMIN', permissions: ['products:read', 'products:write'] }) } },
    ] });
    const component = TestBed.runInInjectionContext(() => new ProductTradeComponent());
    const previous = component.editPrices();
    route.next(convertToParamMap({ id: '2' }));
    const current = component.assignBarcode();
    await Promise.resolve();
    expect(open).toHaveBeenCalledOnce();
    expect(component.busy()).toBe(true);
    oldRequest.next(details('1'));
    await previous;
    expect(component.busy()).toBe(true);
    expect(component.details()?.product.id).toBe('2');
    route.next(convertToParamMap({ id: '3' }));
    expect(dialog.close).toHaveBeenCalledOnce();
    await current;
    expect(component.details()?.product.id).toBe('3');
  });
});
