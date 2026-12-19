export type Cell = string | number;

export interface Sheet {
  title: string;

  columns: string[];

  rows: Cell[][];
}

export interface Report {
  from: string;

  to: string;

  sales: number;

  returns: number;

  net: number;

  expenses: number;

  profit: number;

  outstanding: number;

  costNote: string;

  sheets: Sheet[];
}
