export interface Expense {
  requestId: string;

  spentOn: string;

  category: string;

  amount: number | null;

  mode: string;

  note: string;
}

export interface Report {
  total: number;

  rows: {
    id: number;

    actorId: number;

    spentOn: string;

    category: string;

    amount: number;

    mode: string;

    note: string;

    voidReason: string | null;
  }[];
}
