export interface Supplier {
  readonly id: string;
  readonly name: string;
  readonly phone: string | null;
  readonly gstin: string | null;
  readonly address: string | null;
  readonly active: boolean;
  readonly version: string;
}
export interface SupplierInput {
  readonly name: string;
  readonly phone: string | null;
  readonly gstin: string | null;
  readonly address: string | null;
}
export interface SupplierPage<T> {
  readonly items: readonly T[];
  readonly page: number;
  readonly size: number;
  readonly totalElements: number;
}
export const GSTIN_PATTERN = /^[A-Z0-9]{15}$(?![\s\S])/;
export const SUPPLIER_PHONE_PATTERN = /^[+0-9() ./-]{7,30}$(?![\s\S])/;
export function validSupplier(input: SupplierInput): boolean {
  const name = input.name.trim();
  return !!name && Array.from(name).length <= 200
    && !/[\p{Cc}\uD800-\uDFFF]/u.test(name)
    && (!input.phone || SUPPLIER_PHONE_PATTERN.test(input.phone))
    && (!input.gstin || GSTIN_PATTERN.test(input.gstin))
    && (!input.address || (Array.from(input.address).length <= 500
      && !/[\p{Cc}\uD800-\uDFFF]/u.test(input.address)));
}
