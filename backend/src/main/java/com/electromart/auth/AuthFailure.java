package com.electromart.auth;

public final class AuthFailure extends RuntimeException {
    private final int status;
    private final String code;
    private final int retryAfter;
    public AuthFailure(int status, String code, String message) { this(status, code, message, 0); }
    public AuthFailure(int status, String code, String message, int retryAfter) {
        super(message); this.status = status; this.code = code; this.retryAfter = retryAfter;
    }
    public int status() { return status; }
    public String code() { return code; }
    public int retryAfter() { return retryAfter; }
    public static AuthFailure invalidCredentials() {
        return new AuthFailure(401, "INVALID_CREDENTIALS", "Invalid username or password.");
    }
    public static AuthFailure unauthenticated() {
        return new AuthFailure(401, "UNAUTHENTICATED", "Authentication is required.");
    }
    public static AuthFailure unavailable() {
        return new AuthFailure(503, "AUTH_STORE_UNAVAILABLE", "Authentication is temporarily unavailable.");
    }
}
