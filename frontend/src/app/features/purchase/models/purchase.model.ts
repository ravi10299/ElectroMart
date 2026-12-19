import { ProductUnit } from '../../product/models/product.model';

export type PaymentStatus = 'PAID' | 'PARTIAL' | 'UNPAID';

export interface PurchaseItemRequest {
  productId: number;

  quantity: number;

  unitPrice: number;

  discountAmount: number;

  gstRate: number;
}

export interface PurchaseRequest {
  supplierId: number;

  invoiceNumber: string;

  purchaseDate: string;

  paidAmount: number;

  notes: string | null;

  items: PurchaseItemRequest[];
}

export interface PurchaseSummary {
  id: number;

  supplierId: number;

  supplierName: string;

  supplierCode: string;

  invoiceNumber: string;

  purchaseDate: string;

  subtotal: number;

  discountAmount: number;

  taxableAmount: number;

  taxAmount: number;

  grandTotal: number;

  paidAmount: number;

  dueAmount: number;

  paymentStatus: PaymentStatus;

  createdById: number;

  createdAt: string;
}

export interface PurchaseItemResponse extends PurchaseItemRequest {
  id: number;

  productName: string;

  sku: string;

  unit: ProductUnit;

  grossAmount: number;

  taxableAmount: number;

  taxAmount: number;

  lineTotal: number;
}

export interface PurchaseResponse {
  summary: PurchaseSummary;

  notes: string | null;

  items: PurchaseItemResponse[];
}

export interface PurchasePreview {
  subtotal: number;

  discountAmount: number;

  taxableAmount: number;

  taxAmount: number;

  grandTotal: number;

  paidAmount: number;

  dueAmount: number;
}
