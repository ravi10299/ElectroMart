package com.electromart.auth.web;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import tools.jackson.databind.ObjectMapper;
import com.electromart.auth.AuthFailure;

public final class AuthHttp {
    private static final String CORRELATION = AuthHttp.class.getName() + ".correlation";
    private final ObjectMapper mapper;
    private final Clock clock;
    public AuthHttp(ObjectMapper mapper, Clock clock) { this.mapper = mapper; this.clock = clock; }
    public String correlation(HttpServletRequest request) {
        String value = (String) request.getAttribute(CORRELATION);
        if (value == null) { value = UUID.randomUUID().toString(); request.setAttribute(CORRELATION, value); }
        return value;
    }
    public void headers(HttpServletRequest request, HttpServletResponse response) {
        response.setHeader("X-Correlation-Id", correlation(request));
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Pragma", "no-cache");
    }
    public void error(HttpServletRequest request, HttpServletResponse response, AuthFailure failure) throws IOException {
        headers(request, response);
        response.setStatus(failure.status());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        if (failure.retryAfter() > 0) response.setHeader("Retry-After", Integer.toString(failure.retryAfter()));
        mapper.writeValue(response.getWriter(), errorBody(request, failure));
    }
    public ErrorResponse errorBody(HttpServletRequest request, AuthFailure failure) {
        return new ErrorResponse(false, failure.code(), failure.getMessage(), List.of(), correlation(request), clock.instant());
    }
    public <T> SuccessResponse<T> success(T data, String message) {
        return new SuccessResponse<>(true, message, data, clock.instant());
    }
    public record SuccessResponse<T>(boolean success, String message, T data, Instant timestamp) { }
    public record ErrorResponse(boolean success, String code, String message, List<Object> errors,
            String correlationId, Instant timestamp) { }
}
