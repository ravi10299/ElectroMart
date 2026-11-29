package com.electromart.auth.web;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import com.electromart.auth.AuthFailure;
import com.electromart.auth.AuthProperties;

public final class AuthCookies {
    public static final String REFRESH = "refresh_token";
    public static final String CSRF_SESSION = "electromart_csrf_session";
    private static final String PATH = "/api/v1/auth";
    private final AuthProperties properties;
    private final Clock clock;
    public AuthCookies(AuthProperties properties, Clock clock) { this.properties = properties; this.clock = clock; }
    public String refresh(HttpServletRequest request, boolean cleanup) {
        String result = null;
        int matches = 0;
        if (request.getCookies() != null) {
            for (Cookie cookie : request.getCookies()) if (REFRESH.equals(cookie.getName())) {
                result = cookie.getValue(); matches++;
            }
        }
        if (matches > 1) {
            if (cleanup) return null;
            throw new AuthFailure(400, "INVALID_REQUEST", "The request is invalid.");
        }
        return result;
    }
    public void refresh(HttpServletResponse response, String value, Instant familyExpiry) {
        long seconds = Math.max(0, Duration.between(clock.instant(), familyExpiry).getSeconds());
        if (seconds <= 0) throw AuthFailure.unauthenticated();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie(REFRESH, value, seconds));
    }
    public void invalidateCsrf(HttpServletRequest request, HttpServletResponse response) {
        var session = request.getSession(false);
        if (session != null) session.invalidate();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie(CSRF_SESSION, "", 0));
    }
    public void clear(HttpServletRequest request, HttpServletResponse response) {
        response.addHeader(HttpHeaders.SET_COOKIE, cookie(REFRESH, "", 0));
        invalidateCsrf(request, response);
    }
    private String cookie(String name, String value, long age) {
        return ResponseCookie.from(name, value).httpOnly(true).secure(properties.cookieSecure())
                .sameSite("Strict").path(PATH).maxAge(age).build().toString();
    }
}
