package com.electromart.auth.web;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.Collections;
import java.util.Set;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;
import com.electromart.auth.AuthFailure;
import com.electromart.auth.AuthProperties;
import com.electromart.auth.AuthRateLimiter;
import com.electromart.config.CatalogRoutes;
import com.electromart.config.StorefrontRoutes;

/** Cheap origin, source and body limits run before CSRF verification and password work. */
public final class AuthBoundaryFilter extends OncePerRequestFilter {
    private static final Set<String> COOKIE_POSTS = Set.of("/api/v1/auth/login", "/api/v1/auth/refresh", "/api/v1/auth/logout");
    private final AuthProperties properties;
    private final AuthRateLimiter limits;
    private final AuthHttp http;
    public AuthBoundaryFilter(AuthProperties properties, AuthRateLimiter limits, AuthHttp http) {
        this.properties = properties; this.limits = limits; this.http = http;
    }

    public static boolean cookiePost(HttpServletRequest request) {
        return "POST".equals(request.getMethod()) && COOKIE_POSTS.contains(path(request));
    }
    public static String path(HttpServletRequest request) {
        String path = request.getServletPath();
        return path.isEmpty() ? request.getRequestURI().substring(request.getContextPath().length()) : path;
    }
    public static boolean publicBearerIgnored(HttpServletRequest request) {
        String path = path(request);
        return cookiePost(request) || ("GET".equals(request.getMethod())
                && ("/api/v1/auth/csrf".equals(path) || "/actuator/health".equals(path)));
    }

    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        http.headers(request, response);
        try {
            String path = path(request);
            if (path.startsWith("/api/v1/auth/")) {
                limits.check("auth-global", "all", 1200, Duration.ofMinutes(1));
                String source = request.getRemoteAddr() == null ? "unknown" : request.getRemoteAddr();
                if ("/api/v1/auth/login".equals(path)) limits.check("login-ip", source, 30, Duration.ofMinutes(1));
                if ("/api/v1/auth/refresh".equals(path)) limits.check("refresh-ip", source, 120, Duration.ofMinutes(1));
                if ("/api/v1/auth/csrf".equals(path)) limits.check("csrf-ip", source, 120, Duration.ofMinutes(1));
                if (cookiePost(request)) {
                    validateOrigin(request);
                    if (request.getSession(false) == null) {
                        throw new AuthFailure(403, "CSRF_INVALID", "A fresh CSRF token is required.");
                    }
                }
                if ("POST".equals(request.getMethod())) {
                    if (request.getContentLengthLong() > 4096) throw bodyTooLarge();
                    byte[] body = request.getInputStream().readNBytes(4097);
                    if (body.length > 4096) throw bodyTooLarge();
                    request = new BufferedRequest(request, body);
                }
            }
            if (CatalogRoutes.write(request) || StorefrontRoutes.write(request)) {
                if (request.getContentLengthLong() > 32768) throw bodyTooLarge();
                byte[] body = request.getInputStream().readNBytes(32769);
                if (body.length > 32768) throw bodyTooLarge();
                if (body.length > 0) requireJson(request);
                request = new BufferedRequest(request, body);
            }
            chain.doFilter(request, response);
        }
        catch (AuthFailure failure) { http.error(request, response, failure); }
        catch (DataAccessException failure) { http.error(request, response, AuthFailure.unavailable()); }
        catch (org.apache.catalina.session.TooManyActiveSessionsException failure) {
            http.error(request, response, AuthFailure.unavailable());
        }
    }

    private void validateOrigin(HttpServletRequest request) {
        try {
            String fetchSite = request.getHeader("Sec-Fetch-Site");
            if (fetchSite != null && !Set.of("same-origin", "same-site", "none").contains(fetchSite)) {
                throw new IllegalArgumentException();
            }
            var origins = Collections.list(request.getHeaders("Origin"));
            if (origins.size() > 1) throw new IllegalArgumentException();
            String supplied = origins.isEmpty() ? request.getHeader("Referer") : origins.getFirst();
            if (supplied == null) throw new IllegalArgumentException();
            URI parsed = URI.create(supplied);
            if (!origins.isEmpty() && ((parsed.getPath() != null && !parsed.getPath().isEmpty())
                    || parsed.getQuery() != null)) throw new IllegalArgumentException();
            if (!AuthProperties.origin(properties.allowedOrigin()).equals(AuthProperties.origin(supplied))) {
                throw new IllegalArgumentException();
            }
        }
        catch (IllegalArgumentException ex) {
            throw new AuthFailure(403, "ORIGIN_INVALID", "The request origin is not permitted.");
        }
    }
    private static AuthFailure bodyTooLarge() { return new AuthFailure(413, "REQUEST_TOO_LARGE", "The request is too large."); }

    private static void requireJson(HttpServletRequest request) {
        try {
            String contentType = request.getContentType();
            if (contentType == null) throw new IllegalArgumentException();
            MediaType type = MediaType.parseMediaType(contentType);
            if (!"application".equalsIgnoreCase(type.getType()) || !"json".equalsIgnoreCase(type.getSubtype())) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException failure) {
            throw new AuthFailure(415, "UNSUPPORTED_MEDIA_TYPE", "Use application/json for this request.");
        }
    }

    private static final class BufferedRequest extends HttpServletRequestWrapper {
        private final byte[] bytes;
        BufferedRequest(HttpServletRequest request, byte[] bytes) { super(request); this.bytes = bytes; }
        @Override public int getContentLength() { return bytes.length; }
        @Override public long getContentLengthLong() { return bytes.length; }
        @Override public ServletInputStream getInputStream() {
            var input = new ByteArrayInputStream(bytes);
            return new ServletInputStream() {
                @Override public int read() { return input.read(); }
                @Override public int read(byte[] b, int offset, int length) { return input.read(b, offset, length); }
                @Override public boolean isFinished() { return input.available() == 0; }
                @Override public boolean isReady() { return true; }
                @Override public void setReadListener(ReadListener listener) { throw new IllegalStateException("Async request bodies are not supported."); }
            };
        }
    }
}
