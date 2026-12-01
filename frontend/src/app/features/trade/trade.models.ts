import { Product } from '../catalog/catalog.models';

export type TaxBasis = 'INCLUSIVE' | 'EXCLUSIVE';

export interface PriceInput {
  readonly retailPrice: string;
  readonly wholesalePrice: string | null;
  readonly taxBasis: TaxBasis;
  readonly reason: string;
}

export interface PriceSnapshot {
  readonly id: string;
  readonly productVersion: string;
  readonly retailPrice: string;
  readonly wholesalePrice: string | null;
  readonly taxBasis: TaxBasis;
  readonly changedAt: string;
}

export interface PriceRevision extends PriceSnapshot {
  readonly reason: string;
  readonly changedBy: string;
  readonly changedByName: string;
}

export interface SellingDetails {
  readonly product: Product;
  readonly productUnitId: string;
  readonly version: string;
  readonly currency: 'INR';
  readonly currentPrice: PriceSnapshot | null;
}

export interface BarcodeInput {
  readonly mode: 'MANUAL' | 'GENERATE';
  readonly barcode: string | null;
}

export interface BarcodeRecord {
  readonly id: string;
  readonly barcode: string;
  readonly generated: boolean;
  readonly active: boolean;
  readonly createdAt: string;
  readonly deactivatedAt: string | null;
}

export interface BarcodeMutation {
  readonly version: string;
  readonly barcode: BarcodeRecord;
}

export interface BarcodeLookup {
  readonly barcode: BarcodeRecord;
  readonly sellingDetails: SellingDetails;
}

export interface TradePage<T> {
  readonly items: readonly T[];
  readonly page: number;
  readonly size: number;
  readonly totalElements: number;
  readonly version: string;
}

export interface TradeEditorResult {
  readonly changed?: boolean;
  readonly checkResult?: boolean;
}

export function taxBasisLabel(basis: TaxBasis): string {
  return basis === 'INCLUSIVE' ? 'Tax included' : 'Tax excluded';
}
