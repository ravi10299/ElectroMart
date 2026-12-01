import { describe, expect, it } from 'vitest';
import { GSTIN_PATTERN, SUPPLIER_PHONE_PATTERN, validSupplier } from './supplier.models';

describe('Supplier inputs', () => {
  it('permits optional GSTIN and phone and rejects malformed fields', () => {
    expect(validSupplier({ name: 'Electrical Depot', phone: null, gstin: null, address: null })).toBe(true);
    expect(GSTIN_PATTERN.test('27AAAAA0000A1Z5')).toBe(true);
    expect(GSTIN_PATTERN.test('INVALID')).toBe(false);
    expect(SUPPLIER_PHONE_PATTERN.test('+91 99887 76655')).toBe(true);
    expect(validSupplier({ name: '', phone: null, gstin: null, address: null })).toBe(false);
    expect(validSupplier({ name: 'Depot', phone: 'example.com', gstin: null, address: null })).toBe(false);
    expect(validSupplier({ name: 'Depot', phone: null, gstin: '123', address: null })).toBe(false);
  });
});
