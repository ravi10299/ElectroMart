package com.electromart.auth.dto;

import jakarta.validation.constraints.*;

import java.nio.charset.StandardCharsets;

public record LoginRequest(

        @NotBlank(message = "Email is required")
        @Email(message = "Invalid email address")
        @Size(max = 150)
        String email,

        @NotBlank(message = "Password is required")
        @Size(max = 72)
        String password

) {

    @AssertTrue(message = "Password must not exceed 72 UTF-8 bytes")
    public boolean isPasswordByteLengthValid() {

        return password == null ||
                password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }
}