import { describe, expect, it } from 'vitest';
import { STOCK_QUANTITY, STOCK_RESPONSE, validStockCount } from './inventory.models';

describe('Inventory decimal inputs', () => {
  it('accepts exact nonnegative quantities and rejects floats and exponents', () => {
    for (const value of ['0','1','9999999999999.999999','2.345678']) {
      expect(STOCK_QUANTITY.test(value)).toBe(true);
    }
    for (const value of ['', '00', '01', '-1', '1e3', '1.', '1.1234567', '10000000000000', ' 1']) {
      expect(STOCK_QUANTITY.test(value)).toBe(false);
    }
  });
  it('requires whole counts for piece/box', () => {
    expect(validStockCount('12', false)).toBe(true);
    expect(validStockCount('1.000000', false)).toBe(true);
    expect(validStockCount('1.5', false)).toBe(false);
    expect(validStockCount('1.5', true)).toBe(true);
    expect(STOCK_RESPONSE.test('-2.000000')).toBe(true);
  });
});
