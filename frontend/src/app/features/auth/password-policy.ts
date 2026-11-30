/** Match the server's Unicode/UTF-8 bounds without modifying the password. */
export function passwordPolicyError(value: string): string | null {
  for (let index = 0; index < value.length; index++) {
    const code = value.charCodeAt(index);
    if (code === 0) return 'Passwords cannot contain a NUL character.';
    if (code >= 0xd800 && code <= 0xdbff) {
      const next = value.charCodeAt(++index);
      if (!(next >= 0xdc00 && next <= 0xdfff)) return 'The password contains an invalid Unicode character.';
    } else if (code >= 0xdc00 && code <= 0xdfff) {
      return 'The password contains an invalid Unicode character.';
    }
  }
  if (Array.from(value).length < 12) return 'Use at least 12 characters.';
  if (new TextEncoder().encode(value).length > 72) return 'Use at most 72 UTF-8 bytes. Some characters use more than one byte.';
  return null;
}
