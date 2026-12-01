import { describe, expect, it } from 'vitest';
import { GOODS_COST, GOODS_COST_RESPONSE, GOODS_QUANTITY, goodsQuantity } from './purchase.models';

describe('Goods receipt quantities and costs', () => {
  it('accepts exact base unit quantities without float coercion', () => {
    for (const value of ['1','1.123456','999999999.999999']) {
      expect(GOODS_QUANTITY.test(value)).toBe(true);
    }
    for (const value of ['','0','-1','01','1.1234567','1000000000','1e2',' 1']) {
      expect(goodsQuantity(value,true)).toBe(false);
    }
    expect(goodsQuantity('1.5',false)).toBe(false);
    expect(goodsQuantity('1.000000',false)).toBe(true);
    expect(goodsQuantity('1.5',true)).toBe(true);
  });
  it('requires a written cost while permitting zero reference cost', () => {
    for (const value of ['0','0.0000','12.3456','9999999999.9999'])expect(GOODS_COST.test(value)).toBe(true);
    for (const value of ['','-1','01','1e3','1.23456','10000000000'])expect(GOODS_COST.test(value)).toBe(false);
    expect(GOODS_COST_RESPONSE.test('12.3456')).toBe(true);
  });
});
