import { FormControl, FormGroup } from '@angular/forms';
import { describe, expect, it } from 'vitest';
import { boundedSearch, dateRange, isCalendarDate, taxRateValidator } from './catalog-validation';

describe('Catalogue numeric and date boundaries', () => {
  it('accepts exact percentage boundaries and four decimal places without floating-point rounding', () => {
    for (const value of ['0', '0.0000', '12.3456', '99.9999', '100.0000']) expect(taxRateValidator(new FormControl(value, { nonNullable: true }))).toBeNull();
    for (const value of ['100.0001', '-1', '1e2', 'NaN', '12.34567', ' 1 ', '']) expect(taxRateValidator(new FormControl(value, { nonNullable: true }))).not.toBeNull();
  });

  it('rejects impossible calendar dates and reversed date ranges', () => {
    expect(isCalendarDate('2028-02-29')).toBe(true);
    expect(isCalendarDate('2027-02-29')).toBe(false);
    expect(isCalendarDate('2026-04-31')).toBe(false);
    expect(isCalendarDate('2026-1-2')).toBe(false);
    expect(isCalendarDate('0999-12-31')).toBe(false);
    expect(isCalendarDate('1000-01-01')).toBe(true);
    expect(isCalendarDate('9999-12-31')).toBe(true);
    const form = new FormGroup({ effectiveFrom: new FormControl('2026-11-30'), effectiveTo: new FormControl('2026-11-29') });
    expect(dateRange(form)).toEqual({ dateRange: true });
    form.controls.effectiveTo.setValue('2026-11-30');
    expect(dateRange(form)).toBeNull();
    form.controls.effectiveTo.setValue('');
    expect(dateRange(form)).toBeNull();
  });

  it('bounds search by Unicode code points without splitting a supplementary character', () => {
    expect(boundedSearch(`${'a'.repeat(99)}🔌tail`)).toBe(`${'a'.repeat(99)}🔌`);
    expect(boundedSearch('  cable  ')).toBe('cable');
  });
});
