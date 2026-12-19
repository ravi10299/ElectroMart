package com.electromart.auth.dto;

import jakarta.validation.constraints.*;

import java.nio.charset.StandardCharsets;

public record RegisterRequest(

        @NotBlank(message = "Shop code is required")
        @Size(min = 3, max = 30)
        @Pattern(
                regexp = "[A-Za-z0-9-]+",
                message = "Invalid shop code"
        )
        String shopCode,

        @NotBlank(message = "Shop name is required")
        @Size(max = 150)
        String shopName,

        @NotBlank(message = "Full name is required")
        @Size(max = 100)
        String fullName,

        @NotBlank(message = "Email is required")
        @Email(message = "Invalid email address")
        @Size(max = 150)
        String email,

        @NotBlank(message = "Password is required")
        @Size(
                min = 12,
                max = 72,
                message = "Password must contain 12 to 72 characters"
        )
        String password,

        @Size(max = 20)
        String phone,

        @Size(max = 100)
        String city,

        @Size(max = 100)
        String state

) {

    @AssertTrue(message = "Password must not exceed 72 UTF-8 bytes")
    public boolean isPasswordByteLengthValid() {

        return password == null ||
                password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }
}