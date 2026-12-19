package com.electromart.auth.controller;

import com.electromart.auth.dto.RegisterRequest;
import com.electromart.auth.dto.RegisterResponse;
import com.electromart.auth.service.AuthService;
import com.electromart.common.response.ApiResponse;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import com.electromart.auth.dto.LoginRequest;
import com.electromart.auth.dto.LoginResponse;
import com.electromart.auth.dto.CurrentUserResponse;

import org.springframework.http.CacheControl;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping(
            value = "/register",
            consumes = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<ApiResponse<RegisterResponse>> register(

            @Valid @RequestBody RegisterRequest request) {

        RegisterResponse response =
                authService.register(request);

        return ResponseEntity

                .status(HttpStatus.CREATED)

                .body(
                        ApiResponse.ok(
                                "Shop registered successfully",
                                response
                        )
                );
    }
    @PostMapping("/login")
    public ResponseEntity<ApiResponse<LoginResponse>> login(

            @Valid @RequestBody LoginRequest request) {

        LoginResponse response = authService.login(request);

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        ApiResponse.ok(
                                "Login successful",
                                response
                        )
                );
    }

    @GetMapping("/me")
    public ResponseEntity<ApiResponse<CurrentUserResponse>> me(

            @AuthenticationPrincipal Jwt jwt) {

        CurrentUserResponse response =
                authService.getCurrentUser(jwt.getSubject());

        return ResponseEntity.ok(
                ApiResponse.ok(
                        "User details fetched successfully",
                        response
                )
        );
    }
}