import { describe, expect, it } from 'vitest';
import { passwordPolicyError } from './password-policy';

describe('new password Unicode bounds', () => {
  it('counts characters as Unicode code points rather than UTF-16 code units', () => {
    expect(passwordPolicyError('🔌'.repeat(6))).toBe('Use at least 12 characters.');
    expect(passwordPolicyError('🔌'.repeat(12))).toBeNull();
  });

  it('enforces the 72-byte boundary for ASCII, Hindi and supplementary characters', () => {
    expect(passwordPolicyError('a'.repeat(72))).toBeNull();
    expect(passwordPolicyError('a'.repeat(73))).toContain('72 UTF-8 bytes');
    expect(passwordPolicyError('क'.repeat(24))).toBeNull();
    expect(passwordPolicyError('क'.repeat(25))).toContain('72 UTF-8 bytes');
    expect(passwordPolicyError('🔌'.repeat(18))).toBeNull();
    expect(passwordPolicyError('🔌'.repeat(19))).toContain('72 UTF-8 bytes');
  });

  it('rejects NUL and unpaired surrogates instead of encoding replacements', () => {
    expect(passwordPolicyError('a'.repeat(12) + '\0')).not.toBeNull();
    expect(passwordPolicyError('a'.repeat(12) + '\ud800')).not.toBeNull();
    expect(passwordPolicyError('\udc00' + 'a'.repeat(12))).not.toBeNull();
  });

  it('preserves spaces and does not normalize combining characters', () => {
    expect(passwordPolicyError('  abcd efgh  ')).toBeNull();
    expect(passwordPolicyError('é'.repeat(6))).not.toBeNull();
    expect(passwordPolicyError('e\u0301'.repeat(6))).toBeNull();
  });
});
