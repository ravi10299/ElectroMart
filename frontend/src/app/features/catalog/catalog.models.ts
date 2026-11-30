export type MasterKind = 'categories' | 'brands' | 'units' | 'tax-rates';
export type CatalogKind = MasterKind | 'products';

export interface CatalogRecord {
  readonly id: string;
  readonly active: boolean;
  readonly version: string;
}

export interface NamedMaster extends CatalogRecord { readonly name: string; }
export interface Unit extends NamedMaster { readonly code: string; readonly fractional: boolean; }
export interface TaxRate extends CatalogRecord {
  readonly code: string;
  readonly rate: string;
  readonly effectiveFrom: string;
  readonly effectiveTo: string | null;
}
export type MasterRecord = NamedMaster | Unit | TaxRate;

export interface ProductInput {
  readonly sku: string;
  readonly name: string;
  readonly categoryId: string;
  readonly brandId: string | null;
  readonly baseUnitId: string;
  readonly taxRateId: string;
  readonly hsn: string;
  readonly warrantyMonths: number;
}
export interface Product extends CatalogRecord, ProductInput {
  readonly categoryName: string;
  readonly brandName: string | null;
  readonly baseUnitCode: string;
  readonly baseUnitName: string;
  readonly fractional: boolean;
  readonly taxRateCode: string;
  readonly taxRate: string;
}

export interface CatalogRecords {
  categories: NamedMaster;
  brands: NamedMaster;
  units: Unit;
  'tax-rates': TaxRate;
  products: Product;
}
export interface CatalogInputs {
  categories: { name: string };
  brands: { name: string };
  units: { code: string; name: string; fractional: boolean };
  'tax-rates': { code: string; rate: string; effectiveFrom: string; effectiveTo: string | null };
  products: ProductInput;
}
export interface CatalogPage<T> {
  readonly items: readonly T[];
  readonly page: number;
  readonly size: number;
  readonly totalElements: number;
}
export interface CatalogQuery {
  readonly page?: number;
  readonly size?: number;
  readonly search?: string;
  readonly active?: boolean;
  readonly sort?: string;
}
export interface ReferenceChoice { readonly id: string; readonly label: string; }

export const MASTER_LABELS: Record<MasterKind, { singular: string; plural: string; description: string }> = {
  categories: { singular: 'category', plural: 'Categories', description: 'Group similar products so they are easy to find.' },
  brands: { singular: 'brand', plural: 'Brands', description: 'Keep the brands you stock in one place.' },
  units: { singular: 'unit', plural: 'Units', description: 'Define how a product is measured, such as piece, meter or box.' },
  'tax-rates': { singular: 'tax rate', plural: 'Tax rates', description: 'Maintain the rates and effective dates assigned to products.' },
};

export function masterName(record: MasterRecord): string {
  return 'name' in record ? record.name : record.code;
}

export function referenceLabel(kind: MasterKind, record: MasterRecord): string {
  if (kind === 'units') { const unit = record as Unit; return `${unit.name} (${unit.code})`; }
  if (kind === 'tax-rates') {
    const tax = record as TaxRate;
    return `${tax.code} · ${tax.rate}% · ${tax.effectiveFrom}${tax.effectiveTo ? ' to ' + tax.effectiveTo : ' onward'}`;
  }
  return (record as NamedMaster).name;
}
