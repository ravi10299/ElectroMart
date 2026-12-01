export interface StockBalance {
  readonly productId: string;
  readonly sku: string;
  readonly name: string;
  readonly unitCode: string;
  readonly fractional: boolean;
  readonly active: boolean;
  readonly recorded: boolean;
  readonly counted: boolean;
  readonly quantity: string;
  readonly version: string;
}

export interface StockMovement {
  readonly id: string;
  readonly productId: string;
  readonly adjustmentId: string | null;
  readonly receiptLineId: string | null;
  readonly sourceType: 'PHYSICAL_COUNT' | 'GOODS_RECEIPT';
  readonly delta: string;
  readonly balanceAfter: string;
  readonly occurredAt: string;
  readonly reason: string | null;
}

export interface StockPage<T> {
  readonly items: readonly T[];
  readonly page: number;
  readonly size: number;
  readonly totalElements: number;
}

export interface StockCountInput {
  readonly productId: string;
  readonly countedQuantity: string;
  readonly reason: string;
}

export interface StockCountResult {
  readonly adjustmentId: string;
  readonly productId: string;
  readonly beforeQuantity: string;
  readonly afterQuantity: string;
  readonly delta: string;
  readonly balanceVersion: string;
  readonly postedAt: string;
  readonly replayed: boolean;
}

export const STOCK_QUANTITY = /^(?:0|[1-9][0-9]{0,12})(?:\.[0-9]{1,6})?$/;
export const STOCK_RESPONSE = /^-?(?:0|[1-9][0-9]{0,12})\.[0-9]{6}$/;
export const STOCK_ID = /^[1-9][0-9]{0,18}$/;
export const STOCK_VERSION = /^(?:0|[1-9][0-9]{0,18})$/;

export function validStockCount(value: string, fractional: boolean): boolean {
  return STOCK_QUANTITY.test(value) && (fractional || !value.includes('.') || /^0+$/.test(value.split('.')[1]));
}
