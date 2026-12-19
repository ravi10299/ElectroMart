package com.electromart.common.exception;

import com.electromart.common.response.ApiResponse;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import org.springframework.http.converter.HttpMessageNotReadableException;

import org.springframework.security.access.AccessDeniedException;

import org.springframework.security.authentication.AccountStatusException;
import org.springframework.security.authentication.BadCredentialsException;

import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import org.springframework.web.bind.MethodArgumentNotValidException;

import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.stream.Collectors;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiResponse<Void>>
    handleResourceNotFound(ResourceNotFoundException ex) {

        return ResponseEntity

                .status(HttpStatus.NOT_FOUND)

                .body(
                        ApiResponse.failure(ex.getMessage())
                );

    }


    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<ApiResponse<Void>>
    handleConflict(ConflictException ex) {

        return ResponseEntity

                .status(HttpStatus.CONFLICT)

                .body(
                        ApiResponse.failure(ex.getMessage())
                );

    }


    @ExceptionHandler(BadRequestException.class)
    public ResponseEntity<ApiResponse<Void>>
    handleBadRequest(BadRequestException ex) {

        return ResponseEntity

                .badRequest()

                .body(
                        ApiResponse.failure(ex.getMessage())
                );

    }


    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>>
    handleValidation(MethodArgumentNotValidException ex) {

        String message = ex.getBindingResult()

                .getFieldErrors()

                .stream()

                .map(error ->

                        error.getField() + ": " +
                                error.getDefaultMessage()

                )

                .collect(Collectors.joining("; "));

        return ResponseEntity

                .badRequest()

                .body(
                        ApiResponse.failure(message)
                );

    }


    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class
    })
    public ResponseEntity<ApiResponse<Void>>
    handleInvalidRequest(Exception ex) {

        return ResponseEntity

                .badRequest()

                .body(

                        ApiResponse.failure(
                                "Invalid request data or parameter"
                        )

                );

    }


    @ExceptionHandler({
            BadCredentialsException.class,
            AccountStatusException.class,
            UsernameNotFoundException.class
    })
    public ResponseEntity<ApiResponse<Void>>
    handleAuthentication(AuthenticationException ex) {

        return ResponseEntity

                .status(HttpStatus.UNAUTHORIZED)

                .body(

                        ApiResponse.failure(
                                "Invalid credentials or unavailable account"
                        )

                );

    }


    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>>
    handleAccessDenied(AccessDeniedException ex) {

        return ResponseEntity

                .status(HttpStatus.FORBIDDEN)

                .body(

                        ApiResponse.failure(
                                "You do not have permission to perform this operation"
                        )

                );

    }

}