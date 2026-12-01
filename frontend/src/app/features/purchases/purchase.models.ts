export interface GoodsReceiptLineInput {
  readonly productId: string;
  readonly quantity: string;
  readonly unitCost: string;
}
export interface GoodsReceiptInput {
  readonly supplierId: string;
  readonly documentReference: string;
  readonly documentDate: string;
  readonly items: readonly GoodsReceiptLineInput[];
}
export interface GoodsReceiptLine {
  readonly id: string;
  readonly productId: string;
  readonly sku: string;
  readonly productName: string;
  readonly unitCode: string;
  readonly quantity: string;
  readonly unitCost: string;
  readonly lineTotal: string;
}
export interface GoodsReceiptSummary {
  readonly id: string;
  readonly supplierId: string;
  readonly supplierName: string;
  readonly documentReference: string;
  readonly documentDate: string;
  readonly totalCost: string;
  readonly lineCount: number;
  readonly postedAt: string;
}
export interface GoodsReceipt {
  readonly summary: GoodsReceiptSummary;
  readonly items: readonly GoodsReceiptLine[];
  readonly replayed: boolean;
}
export interface GoodsReceiptPage<T> {
  readonly items: readonly T[];
  readonly page: number;
  readonly size: number;
  readonly totalElements: number;
}
export const GOODS_QUANTITY = /^(?:0|[1-9][0-9]{0,8})(?:\.[0-9]{1,6})?$(?![\s\S])/;
export const GOODS_COST = /^(?:0|[1-9][0-9]{0,9})(?:\.[0-9]{1,4})?$(?![\s\S])/;
export const GOODS_COST_RESPONSE = /^(?:0|[1-9][0-9]{0,14})\.[0-9]{4}$(?![\s\S])/;
export const GOODS_QUANTITY_RESPONSE = /^(?:0|[1-9][0-9]{0,12})\.[0-9]{6}$(?![\s\S])/;
export function goodsQuantity(value:string,fractional:boolean):boolean {
  return GOODS_QUANTITY.test(value) && !/^0(?:\.0+)?$/.test(value)
    && (fractional||!value.includes('.')||/^0+$/.test(value.split('.')[1]));
}
