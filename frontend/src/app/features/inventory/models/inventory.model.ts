import type { ProductUnit } from '../../product/models/product.model';

export type StockStatus = 'IN_STOCK' | 'LOW_STOCK' | 'OUT_OF_STOCK';
export type AdjustmentType = 'OPENING_STOCK' | 'ADJUSTMENT_IN' | 'ADJUSTMENT_OUT';
export type MovementType = 'PURCHASE_IN' | AdjustmentType;

export interface InventoryRow {
  productId: number;
  productName: string;
  sku: string;
  categoryId: number;
  categoryName: string;
  unit: ProductUnit;
  productActive: boolean;
  quantity: number;
  lowStockLimit: number;
  stockStatus: StockStatus;
}

export interface InventorySummary {
  activeProducts: number;
  inStock: number;
  lowStock: number;
  outOfStock: number;
}

export interface InventoryFilters {
  search: string;
  categoryId: number | null;
  status: StockStatus | 'ALL';
}

export interface StockAdjustmentRequest {
  productId: number;
  movementType: AdjustmentType;
  quantity: number;
  reason: string;
  requestId: string;
}

export interface StockMovementResponse {
  id: number;
  productId: number;
  movementType: MovementType;
  quantityChange: number;
  balanceAfter: number;
  reason: string | null;
  purchaseId: number | null;
  createdByName: string;
  createdAt: string;
}
