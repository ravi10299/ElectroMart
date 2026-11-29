package com.electromart.auth;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PasswordServiceTest {
    private static final PasswordService PASSWORDS = new PasswordService();

    @Test
    void minimumCountsUnicodeCodePointsRatherThanUtf16Units() {
        String face = "\uD83D\uDE42";
        assertThat(PASSWORDS.acceptableForVerification(face.repeat(11))).isFalse();
        assertThat(PASSWORDS.acceptableForVerification(face.repeat(12))).isTrue();
        assertThat(PASSWORDS.acceptableForVerification("x".repeat(11))).isFalse();
    }

    @Test
    void maximumCountsUtf8BytesWithoutTruncatingMultibyteCharacters() {
        String exact = "\u0905".repeat(24);
        assertThat(exact.getBytes(StandardCharsets.UTF_8)).hasSize(72);
        assertThatCode(() -> PASSWORDS.validateNewPassword(exact)).doesNotThrowAnyException();
        assertThat(PASSWORDS.acceptableForVerification("\u0905".repeat(25))).isFalse();
        assertThat(PASSWORDS.acceptableForVerification("\u00e9".repeat(36))).isTrue();
        assertThat(PASSWORDS.acceptableForVerification("\u00e9".repeat(37))).isFalse();
    }

    @Test
    void nulAndUnpairedSurrogatesAreRejectedBeforeEncoding() {
        for (String input : new String[] {"fixture\0password", "fixture-password-\uD800",
                "fixture-password-\uDC00", "fixture-password-\uD800x"}) {
            assertThat(PASSWORDS.acceptableForVerification(input)).isFalse();
            assertThatThrownBy(() -> PASSWORDS.encode(input))
                    .isInstanceOfSatisfying(AuthFailure.class,
                            failure -> assertThat(failure.code()).isEqualTo("PASSWORD_POLICY"));
        }
    }

    @Test
    void encodingUsesVersionedCostTwelveBcryptWithFreshSalts() {
        String input = "Fixture only salted passphrase";
        String first = PASSWORDS.encode(input);
        String second = PASSWORDS.encode(input);
        assertThat(first).matches("\\{bcrypt\\}\\$2[aby]\\$12\\$[./A-Za-z0-9]{53}");
        assertThat(second).isNotEqualTo(first);
        assertThat(PASSWORDS.matches(input, first)).isTrue();
        assertThat(PASSWORDS.matches("Fixture only wrong passphrase", first)).isFalse();
    }

    @Test
    void passwordVerificationPreservesWhitespaceCaseAndUnicodeRepresentation() {
        String original = "  Caf\u00e9 fixture passphrase  ";
        String encoded = PASSWORDS.encode(original);
        assertThat(PASSWORDS.matches(original, encoded)).isTrue();
        assertThat(PASSWORDS.matches(original.trim(), encoded)).isFalse();
        assertThat(PASSWORDS.matches("  CAF\u00c9 fixture passphrase  ", encoded)).isFalse();
        assertThat(PASSWORDS.matches("  Cafe\u0301 fixture passphrase  ", encoded)).isFalse();
    }

    @Test
    void verificationRejectsOverlongPasswordsInsteadOfBcryptPrefixMatching() {
        String prefix = "Exact byte boundary: ";
        String accepted = prefix + "x".repeat(72 - prefix.length());
        assertThat(accepted.getBytes(StandardCharsets.UTF_8)).hasSize(72);
        String encoded = PASSWORDS.encode(accepted);
        assertThat(PASSWORDS.matches(accepted, encoded)).isTrue();
        assertThat(PASSWORDS.matches(accepted + "x", encoded)).isFalse();
        assertThat(PASSWORDS.matches(accepted, "not-an-encoded-password")).isFalse();
    }

    @Test
    void maintainedDenylistRejectsCommonPasswordsRegardlessOfCase() {
        // This 12-character entry is present in the vendored common-password list.
        for (String common : new String[] {"unbelievable", "UNBELIEVABLE"}) {
            assertThatThrownBy(() -> PASSWORDS.validateNewPassword(common))
                    .isInstanceOfSatisfying(AuthFailure.class,
                            failure -> assertThat(failure.code()).isEqualTo("PASSWORD_POLICY"));
        }
    }

    @Test
    void usernamesAreCanonicalAsciiAndDoNotAcceptUnicodeLookalikesOrWhitespace() {
        assertThat(PasswordService.canonicalUsername("RAVI.User_01")).isEqualTo("ravi.user_01");
        for (String invalid : new String[] {"\u212Aate", " ravi", "ravi ", "ab", "_ravi", "ravi/name"}) {
            assertThatThrownBy(() -> PasswordService.canonicalUsername(invalid)).isInstanceOf(AuthFailure.class);
        }
    }
}
