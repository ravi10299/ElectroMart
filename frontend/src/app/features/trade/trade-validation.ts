import { AbstractControl, ValidationErrors } from '@angular/forms';

// The final negative lookahead also rejects a trailing newline (JavaScript $ alone does not).
export const MONEY_PATTERN = /^(0|[1-9][0-9]{0,14})(\.[0-9]{1,4})?$(?![\s\S])/;
export const MONEY_RESPONSE_PATTERN = /^(0|[1-9][0-9]{0,14})\.[0-9]{4}$(?![\s\S])/;
export const BARCODE_PATTERN = /^[A-Za-z0-9][A-Za-z0-9._/-]{0,99}$(?![\s\S])/;
const MAX_INT64 = '9223372036854775807';

export function isDecimalId(value: unknown, allowZero = false): value is string {
  return typeof value === 'string' && (allowZero ? /^(0|[1-9][0-9]*)$(?![\s\S])/ : /^[1-9][0-9]*$(?![\s\S])/).test(value)
    && (value.length < MAX_INT64.length || (value.length === MAX_INT64.length && value <= MAX_INT64));
}

export function money(control: AbstractControl): ValidationErrors | null {
  return typeof control.value === 'string' && MONEY_PATTERN.test(control.value) ? null : { money: true };
}

export function optionalMoney(control: AbstractControl): ValidationErrors | null {
  return control.value === '' ? null : money(control);
}

export function barcode(control: AbstractControl): ValidationErrors | null {
  return typeof control.value === 'string' && BARCODE_PATTERN.test(control.value) ? null : { barcode: true };
}

export function reason(control: AbstractControl): ValidationErrors | null {
  if (typeof control.value !== 'string') return { reason: true };
  const rawPoints = Array.from(control.value);
  if (/\p{Cc}/u.test(control.value)
    || rawPoints.some(point => { const code = point.codePointAt(0)!; return code >= 0xd800 && code <= 0xdfff; })) return { reason: true };
  const value = control.value.trim();
  const points = Array.from(value);
  return points.length >= 1 && points.length <= 255 ? null : { reason: true };
}
