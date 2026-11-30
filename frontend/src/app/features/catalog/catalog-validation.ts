import { AbstractControl, ValidationErrors } from '@angular/forms';

export function nonblank(control: AbstractControl<string>): ValidationErrors | null {
  return control.value.trim() ? null : { required: true };
}

export function taxRateValidator(control: AbstractControl<string>): ValidationErrors | null {
  const value = control.value;
  if (!/^(0|[1-9][0-9]{0,2})(\.[0-9]{1,4})?$/.test(value)) return { taxRate: true };
  const [whole, fraction = ''] = value.split('.');
  return BigInt(whole) * 10_000n + BigInt(fraction.padEnd(4, '0')) <= 1_000_000n ? null : { taxRate: true };
}

export function isCalendarDate(value: string): boolean {
  if (!/^[1-9][0-9]{3}-\d{2}-\d{2}$/.test(value)) return false;
  const date = new Date(`${value}T00:00:00Z`);
  return Number.isFinite(date.getTime()) && date.toISOString().slice(0, 10) === value;
}

export function boundedSearch(value: string): string {
  return Array.from(value.trim()).slice(0, 100).join('');
}

export function calendarDate(control: AbstractControl<string>): ValidationErrors | null {
  return !control.value || isCalendarDate(control.value) ? null : { date: true };
}

export function dateRange(control: AbstractControl): ValidationErrors | null {
  const from = control.get('effectiveFrom')?.value as string;
  const to = control.get('effectiveTo')?.value as string;
  return from && to && isCalendarDate(from) && isCalendarDate(to) && to < from ? { dateRange: true } : null;
}

export function todayLocal(): string {
  const today = new Date();
  return `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}-${String(today.getDate()).padStart(2, '0')}`;
}
