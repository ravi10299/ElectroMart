import { describe, expect, it } from 'vitest';
import { supplierId, SUPPLIER_GSTIN, supplierPhoneValid } from './supplier.models';

describe('Supplier identifiers and contact format', () => {
  it('accepts lossless bigint identifiers and versions', () => {
    for (const id of ['1', '9007199254740993', '9223372036854775807']) {
      expect(supplierId(id)).toBe(true);
    }
    for (const id of ['0', '01', '-1', '9223372036854775808', 1, 'abc']) {
      expect(supplierId(id)).toBe(false);
    }
    expect(supplierId('0', true)).toBe(true);
  });
  it('validates GSTIN structure but does not claim verified registration', () => {
    expect(SUPPLIER_GSTIN.test('09ABCDE1234F1Z2')).toBe(true);
    expect(SUPPLIER_GSTIN.test('09abcde1234f1z2')).toBe(true);
    expect(SUPPLIER_GSTIN.test('INVALIDGSTIN')).toBe(false);
  });
  it('requires sensible optional phone text and six digits', () => {
    expect(supplierPhoneValid('')).toBe(true);
    expect(supplierPhoneValid('+91 90000 00000')).toBe(true);
    expect(supplierPhoneValid('call me')).toBe(false);
    expect(supplierPhoneValid('123')).toBe(false);
  });
});
