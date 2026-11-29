package com.electromart.auth;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/** Bounded BCrypt work; accepted secrets are never normalized or truncated. */
public final class PasswordService {
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(12);
    private final Semaphore capacity = new Semaphore(8, true);
    private final Semaphore workers = new Semaphore(4, true);
    private final Set<String> denied;
    private final String dummyPassword = UUID.randomUUID().toString();
    private final String dummyHash;

    public PasswordService() {
        try (var stream = PasswordService.class.getResourceAsStream("/security/common-passwords.txt")) {
            if (stream == null) throw new IllegalStateException("Password policy resource is missing.");
            try (var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                denied = reader.lines().filter(s -> !s.isEmpty())
                        .map(s -> s.toLowerCase(Locale.ROOT)).collect(Collectors.toUnmodifiableSet());
            }
        } catch (java.io.IOException exception) {
            throw new IllegalStateException("Password policy resource cannot be loaded.");
        }
        dummyHash = encoder.encode(dummyPassword);
    }

    public static String canonicalUsername(String value) {
        if (value == null || !value.matches("[A-Za-z0-9][A-Za-z0-9._-]{2,99}")) throw invalidUsername();
        String canonical = value.toLowerCase(Locale.ROOT);
        if (!canonical.matches("[a-z0-9][a-z0-9._-]{2,99}")) throw invalidUsername();
        return canonical;
    }

    private static AuthFailure invalidUsername() {
        return new AuthFailure(400, "VALIDATION_ERROR", "Username must contain 3 to 100 ASCII letters, digits, dots, underscores or hyphens and start with a letter or digit.");
    }

    public boolean acceptableForVerification(String value) {
        if (value == null || value.length() > 72 || value.indexOf('\0') >= 0) return false;
        for (int index = 0; index < value.length(); index++) {
            char ch = value.charAt(index);
            if (Character.isHighSurrogate(ch)) {
                if (++index >= value.length() || !Character.isLowSurrogate(value.charAt(index))) return false;
            } else if (Character.isLowSurrogate(ch)) return false;
        }
        return value.codePointCount(0, value.length()) >= 12
                && value.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    public void validateNewPassword(String password) {
        if (!acceptableForVerification(password)) {
            throw new AuthFailure(400, "PASSWORD_POLICY", "Password must have at least 12 Unicode characters, at most 72 UTF-8 bytes, and no NUL or malformed Unicode.");
        }
        if (denied.contains(password.toLowerCase(Locale.ROOT))) {
            throw new AuthFailure(400, "PASSWORD_POLICY", "Choose a password that is not commonly used.");
        }
    }

    public String encode(String password) {
        validateNewPassword(password);
        return bounded(() -> "{bcrypt}" + encoder.encode(password));
    }

    public boolean matches(String password, String encoded) {
        if (!acceptableForVerification(password) || encoded == null
                || !encoded.matches("\\{bcrypt\\}\\$2[aby]\\$12\\$[./A-Za-z0-9]{53}")) {
            dummyCheck(password);
            return false;
        }
        return bounded(() -> encoder.matches(password, encoded.substring(8)));
    }

    public void dummyCheck(String password) {
        bounded(() -> encoder.matches(acceptableForVerification(password) ? password : dummyPassword, dummyHash));
    }

    private <T> T bounded(Supplier<T> work) {
        if (!capacity.tryAcquire()) throw busy();
        boolean acquired = false;
        try {
            acquired = workers.tryAcquire(200, TimeUnit.MILLISECONDS);
            if (!acquired) throw busy();
            return work.get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw busy();
        } finally {
            if (acquired) workers.release();
            capacity.release();
        }
    }

    private static AuthFailure busy() {
        return new AuthFailure(429, "RATE_LIMITED", "Too many authentication attempts. Try again shortly.", 1);
    }
}
