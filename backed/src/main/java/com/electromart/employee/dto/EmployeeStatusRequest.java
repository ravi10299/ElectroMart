package com.electromart.employee.dto;

import jakarta.validation.constraints.NotNull;

public record EmployeeStatusRequest(

        @NotNull(message = "Account status is required")
        Boolean active

) {
}