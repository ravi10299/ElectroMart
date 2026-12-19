export interface SupplierRequest {
  supplierCode: string;

  companyName: string;

  contactPerson: string | null;

  phone: string | null;

  email: string | null;

  gstin: string | null;

  pan: string | null;

  address: string | null;

  city: string | null;

  state: string | null;

  pinCode: string | null;

  openingBalance: number;

  creditLimit: number | null;

  paymentTermsDays: number;
}

export interface SupplierResponse extends SupplierRequest {
  id: number;

  active: boolean;

  createdAt: string;

  updatedAt: string;
}

export interface SupplierFilters {
  search: string;

  active: boolean | null;
}

export interface SupplierStatusRequest {
  active: boolean;
}
