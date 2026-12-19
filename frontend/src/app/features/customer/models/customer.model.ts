export interface CustomerRequest {
  name: string;
  phone: string;
  email: string | null;
  businessName: string | null;
  gstin: string | null;
  address: string | null;
  creditLimit: number;
  version?: number;
}

export interface Customer extends CustomerRequest {
  id: number;
  active: boolean;
  version: number;
}

export interface CustomerFilters {
  search: string;
  active: boolean | null;
}
