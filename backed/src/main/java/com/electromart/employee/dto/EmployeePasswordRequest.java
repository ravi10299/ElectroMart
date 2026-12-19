package com.electromart.employee.dto;

import jakarta.validation.constraints.*;

import java.nio.charset.StandardCharsets;

public record EmployeePasswordRequest(

        @NotBlank(message = "New password is required")
        @Size(
                min = 12,
                max = 72,
                message = "Password must contain 12 to 72 characters"
        )
        String password

) {

    @AssertTrue(message = "Password must not exceed 72 UTF-8 bytes")
    public boolean isPasswordByteLengthValid() {

        return password == null ||
                password.getBytes(
                        StandardCharsets.UTF_8
                ).length <= 72;

    }

}