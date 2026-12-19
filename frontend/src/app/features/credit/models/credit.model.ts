export interface Account {
  id: number;

  name: string;

  phone: string;

  creditLimit: number;

  due: number;
}

export interface Bill {
  saleId: number;

  createdAt: string;

  total: number;

  paid: number;

  due: number;
}

export interface Payment {
  requestId: string;

  saleId: number;

  amount: number;

  expectedDue: number;

  mode: 'CASH' | 'UPI' | 'CARD';
}

export interface Ledger {
  account: Account;

  bills: Bill[];

  payments: {
    id: number;

    saleId: number;

    amount: number;

    mode: string;

    collectedBy: number;

    createdAt: string;
  }[];
}
