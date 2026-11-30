package com.electromart.auth.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.dao.DataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import com.electromart.auth.AuthFailure;

@RestControllerAdvice
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class AuthExceptionHandler {
    private final AuthHttp http;
    public AuthExceptionHandler(AuthHttp http) { this.http = http; }
    @ExceptionHandler(AuthFailure.class)
    public ResponseEntity<AuthHttp.ErrorResponse> auth(AuthFailure failure, HttpServletRequest request,
            HttpServletResponse response) {
        http.headers(request, response);
        if (failure.retryAfter() > 0) response.setHeader("Retry-After", Integer.toString(failure.retryAfter()));
        return ResponseEntity.status(failure.status()).body(http.errorBody(request, failure));
    }
    @ExceptionHandler({DataAccessException.class, org.apache.catalina.session.TooManyActiveSessionsException.class})
    public ResponseEntity<AuthHttp.ErrorResponse> unavailable(Exception failure, HttpServletRequest request,
            HttpServletResponse response) { return auth(AuthFailure.unavailable(), request, response); }
    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentNotValidException.class,
            org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,
            org.springframework.web.bind.MissingServletRequestParameterException.class,
            org.springframework.web.bind.MissingRequestHeaderException.class,
            org.springframework.web.method.annotation.HandlerMethodValidationException.class})
    public ResponseEntity<AuthHttp.ErrorResponse> malformed(Exception failure, HttpServletRequest request,
            HttpServletResponse response) {
        return auth(new AuthFailure(400, "INVALID_REQUEST", "The request is invalid."), request, response);
    }
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<AuthHttp.ErrorResponse> unsupportedMedia(HttpMediaTypeNotSupportedException failure,
            HttpServletRequest request, HttpServletResponse response) {
        return auth(new AuthFailure(415, "UNSUPPORTED_MEDIA_TYPE", "Use application/json for request bodies."), request, response);
    }
    @ExceptionHandler(Exception.class)
    public ResponseEntity<AuthHttp.ErrorResponse> unexpected(Exception failure, HttpServletRequest request,
            HttpServletResponse response) {
        return auth(new AuthFailure(500, "INTERNAL_ERROR", "The request could not be completed."), request, response);
    }
}
