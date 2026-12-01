export interface Supplier {
  readonly id: string;
  readonly version: string;
  readonly name: string;
  readonly phone: string | null;
  readonly gstin: string | null;
  readonly address: string | null;
  readonly active: boolean;
}

export interface SupplierInput {
  readonly name: string;
  readonly phone: string | null;
  readonly gstin: string | null;
  readonly address: string | null;
}

export interface SupplierPage {
  readonly items: readonly Supplier[];
  readonly page: number;
  readonly size: number;
  readonly totalElements: number;
}

export interface SupplierQuery {
  readonly page?: number;
  readonly size?: number;
  readonly search?: string;
  readonly active?: boolean;
}

const MAX_ID=9223372036854775807n;
export function supplierId(value: unknown, allowZero=false): value is string {
  if (typeof value !== 'string' || !/^(?:0|[1-9][0-9]{0,18})$/.test(value)) return false;
  return (allowZero || value !== '0') && BigInt(value) <= MAX_ID;
}

export const SUPPLIER_GSTIN=/^[0-9]{2}[A-Za-z]{5}[0-9]{4}[A-Za-z][A-Za-z0-9]Z[A-Za-z0-9]$/i;
export const SUPPLIER_PHONE=/^[+0-9() .-]{6,30}$/;
export function supplierPhoneValid(value: string): boolean {
  return value.trim() === '' || (SUPPLIER_PHONE.test(value.trim())
    && value.replace(/[^0-9]/g,'').length >= 6);
}
