export interface DashboardData {
  asOf: string;

  todaySales: number;

  monthRevenue: number;

  todayProfit: number;

  fallbackLines: number;

  counts: {
    products: number;
    customers: number;
    suppliers: number | null;
    due: number;
    openBills: number;
  };

  trend: {
    month: string;
    sales: number;
    expenses: number;
  }[];

  modes: {
    name: string;
    amount: number;
  }[];

  recent: {
    id: number;
    time: string;
    mode: string;
    amount: number;
  }[];

  top: {
    name: string;
    unit: string;
    qty: number;
    amount: number;
  }[];

  low: {
    name: string;
    unit: string;
    qty: number;
    total: number;
  }[];
}
