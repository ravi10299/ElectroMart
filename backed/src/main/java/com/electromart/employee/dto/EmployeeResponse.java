package com.electromart.employee.dto;

import com.electromart.user.enums.Role;

import java.time.LocalDateTime;

public record EmployeeResponse(

        Long id,

        String fullName,

        String email,

        String phone,

        Role role,

        boolean active,

        LocalDateTime createdAt,

        LocalDateTime updatedAt

) {
}