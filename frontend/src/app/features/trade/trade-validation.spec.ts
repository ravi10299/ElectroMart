import { FormControl } from '@angular/forms';
import { describe, expect, it } from 'vitest';
import { barcode, isDecimalId, money, optionalMoney, reason } from './trade-validation';

describe('Selling price and barcode validation', () => {
  it('accepts zero and the exact DECIMAL(19,4) boundary without coercion', () => {
    for (const value of ['0', '0.0000', '0.0001', '125.3456', '999999999999999.9999']) {
      expect(money(new FormControl(value))).toBeNull();
    }
  });

  it('rejects rounding, exponents, whitespace, numeric values, signs and noncanonical leading zeros', () => {
    for (const value of ['', '00', '01.25', '.5', '1.', '-1', '+1', '1e3', '1,000', ' 1', '1 ', '1\n',
      '0.00001', '1000000000000000', 1.5, null]) {
      expect(money(new FormControl(value))).not.toBeNull();
    }
  });

  it('distinguishes optional wholesale from an explicit zero', () => {
    expect(optionalMoney(new FormControl(''))).toBeNull();
    expect(optionalMoney(new FormControl('0'))).toBeNull();
    expect(optionalMoney(new FormControl(' '))).not.toBeNull();
  });

  it('accepts exact ASCII identifiers without losing case or leading zeros', () => {
    for (const value of ['0000123', 'aBC-123/4.5_6', 'A'.repeat(100)]) expect(barcode(new FormControl(value))).toBeNull();
    for (const value of ['', '-A', 'A'.repeat(101), ' code', 'code ', 'code\n', 'नमस्ते', 'code?1']) {
      expect(barcode(new FormControl(value))).not.toBeNull();
    }
  });

  it('bounds string IDs and versions to signed BIGINT without Number conversion', () => {
    for (const value of ['1', '9007199254740993', '9223372036854775807']) expect(isDecimalId(value)).toBe(true);
    for (const value of ['0', '01', '-1', '9223372036854775808', '1\n', 9007199254740992]) expect(isDecimalId(value)).toBe(false);
    expect(isDecimalId('0', true)).toBe(true);
  });

  it('counts reasons as Unicode code points and rejects control or malformed text', () => {
    expect(reason(new FormControl('  Initial selling prices  '))).toBeNull();
    expect(reason(new FormControl('💡'.repeat(255)))).toBeNull();
    for (const value of ['', '   ', '💡'.repeat(256), 'first\nsecond', 'first\n', '\tfirst', 'nul\u0000', 'bad\ud800']) {
      expect(reason(new FormControl(value))).not.toBeNull();
    }
  });
});
