import type { Receipt } from '../../billing/billing.service';

export interface ReturnForm {
  requestId: string;

  productId: number;

  quantity: number;

  restock: boolean;

  mode: string;

  reason: string;
}

export interface Quote {
  revision: number;

  amount: number;

  gst: number;

  adjusted: number;

  refund: number;
}

export interface Detail {
  receipt: Receipt;

  history: {
    id: number;

    productId: number;

    quantity: number;

    amount: number;

    adjusted: number;

    refund: number;

    mode: string;

    reason: string;

    movementId: number | null;

    createdAt: string;
  }[];
}

export interface Approval {
  id: number;

  form: ReturnForm;

  quote: Quote;
}
