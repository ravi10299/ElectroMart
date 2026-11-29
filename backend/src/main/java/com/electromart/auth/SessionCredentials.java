package com.electromart.auth;

/** Internal transfer only. Never serialize or log the raw refresh credential. */
public record SessionCredentials(AuthPrincipal principal, String refreshToken) {
    @Override public String toString() { return "SessionCredentials[redacted]"; }
}
