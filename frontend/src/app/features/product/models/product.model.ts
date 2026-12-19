export type ProductUnit = 'PCS' | 'METER' | 'ROLL' | 'BOX' | 'SET' | 'KG' | 'PAIR' | 'PACK';

export interface ProductRequest {
  name: string;

  sku: string;

  barcode: string | null;

  modelNumber: string | null;

  description: string | null;

  categoryId: number;

  brandId: number | null;

  hsnCode: string | null;

  gstRate: number;

  purchasePrice: number;

  retailPrice: number;

  wholesalePrice: number;

  mrp: number;

  unit: ProductUnit;

  lowStockLimit: number;

  warrantyMonths: number;
}

export interface ProductResponse extends Omit<ProductRequest, 'purchasePrice'> {
  id: number;

  purchasePrice: number | null;

  categoryName: string;

  brandName: string | null;

  active: boolean;

  createdAt: string;

  updatedAt: string;
}

export interface ProductOption {
  id: number;

  name: string;

  active: boolean;
}

export interface ProductOptionsResponse {
  categories: ProductOption[];

  brands: ProductOption[];

  units: ProductUnit[];
}

export interface ProductFilters {
  search: string;

  categoryId: number | null;

  brandId: number | null;

  active: boolean | null;
}

export interface ProductStatusRequest {
  active: boolean;
}
