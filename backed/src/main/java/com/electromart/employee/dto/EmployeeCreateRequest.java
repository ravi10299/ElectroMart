package com.electromart.employee.dto;

import com.electromart.user.enums.Role;

import jakarta.validation.constraints.*;

import java.nio.charset.StandardCharsets;

public record EmployeeCreateRequest(

        @NotBlank(message = "Full name is required")
        @Size(max = 100)
        String fullName,

        @NotBlank(message = "Email is required")
        @Email(message = "Invalid email address")
        @Size(max = 150)
        String email,

        @Size(max = 20)
        String phone,

        @NotNull(message = "Role is required")
        Role role,

        @NotBlank(message = "Password is required")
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