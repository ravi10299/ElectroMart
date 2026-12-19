export interface Source {
  type: 'PURCHASE' | 'RECEIPT' | 'MANUAL';
  sourceId: number | null;
  supplierId: number;
  supplier: string;
  number: string | null;
  date: string | null;
  total: number | null;
  paid: number | null;
}

export interface Bill {
  id: number;
  supplierId: number;
  supplier: string;
  number: string;
  date: string;
  total: number;
  prior: number;
  paid: number;
  due: number;
}

export interface Receipt {
  id: number;
  invoiceId: number;
  actorId: number;
  amount: number;
  mode: string;
  reference: string | null;
  balance: number;
  time: string;
}

export interface Book {
  sources: Source[];
  bills: Bill[];
  receipts: Receipt[];
}

export interface Payment {
  requestId: string;
  invoiceId: number;
  expectedDue: number;
  amount: number;
  mode: string;
  reference: string;
}
