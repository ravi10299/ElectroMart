package com.electromart.employee.dto;

import com.electromart.user.enums.Role;

import jakarta.validation.constraints.*;

public record EmployeeUpdateRequest(

        @NotBlank(message = "Full name is required")
        @Size(max = 100)
        String fullName,

        @Size(max = 20)
        String phone,

        @NotNull(message = "Role is required")
        Role role

) {
}