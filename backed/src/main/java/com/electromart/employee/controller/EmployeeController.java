package com.electromart.employee.controller;

import com.electromart.common.response.ApiResponse;
import com.electromart.common.response.PageResponse;

import com.electromart.employee.dto.*;
import com.electromart.employee.service.EmployeeService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/employees")
@RequiredArgsConstructor
public class EmployeeController {

    private final EmployeeService employeeService;


    // Get Employees

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<EmployeeResponse>>>
    getEmployees(

            @AuthenticationPrincipal Jwt jwt,

            @RequestParam(
                    name = "page",
                    defaultValue = "0"
            )
            int page,

            @RequestParam(
                    name = "size",
                    defaultValue = "10"
            )
            int size,

            @RequestParam(
                    name = "search",
                    defaultValue = ""
            )
            String search

    ) {

        PageResponse<EmployeeResponse> response =
                employeeService.getEmployees(
                        jwt,
                        page,
                        size,
                        search
                );

        return ResponseEntity.ok(

                ApiResponse.ok(
                        "Employees fetched successfully",
                        response
                )

        );

    }


    // Create Employee

    @PostMapping
    public ResponseEntity<ApiResponse<EmployeeResponse>>
    createEmployee(

            @AuthenticationPrincipal Jwt jwt,

            @Valid @RequestBody
            EmployeeCreateRequest request

    ) {

        EmployeeResponse response =
                employeeService.createEmployee(jwt, request);

        return ResponseEntity

                .status(HttpStatus.CREATED)

                .body(

                        ApiResponse.ok(
                                "Employee created successfully",
                                response
                        )

                );

    }


    // Update Employee

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<EmployeeResponse>>
    updateEmployee(

            @AuthenticationPrincipal Jwt jwt,

            @PathVariable("id") Long id,

            @Valid @RequestBody
            EmployeeUpdateRequest request

    ) {

        EmployeeResponse response =
                employeeService.updateEmployee(
                        jwt,
                        id,
                        request
                );

        return ResponseEntity.ok(

                ApiResponse.ok(
                        "Employee updated successfully",
                        response
                )

        );

    }


    // Update Employee Status

    @PatchMapping("/{id}/status")
    public ResponseEntity<ApiResponse<EmployeeResponse>>
    updateStatus(

            @AuthenticationPrincipal Jwt jwt,

            @PathVariable("id") Long id,

            @Valid @RequestBody
            EmployeeStatusRequest request

    ) {

        EmployeeResponse response =
                employeeService.updateStatus(
                        jwt,
                        id,
                        request
                );

        return ResponseEntity.ok(

                ApiResponse.ok(
                        "Employee status updated successfully",
                        response
                )

        );

    }


    // Reset Employee Password

    @PutMapping("/{id}/password")
    public ResponseEntity<ApiResponse<EmployeeResponse>>
    resetPassword(

            @AuthenticationPrincipal Jwt jwt,

            @PathVariable("id") Long id,

            @Valid @RequestBody
            EmployeePasswordRequest request

    ) {

        EmployeeResponse response =
                employeeService.resetPassword(
                        jwt,
                        id,
                        request
                );

        return ResponseEntity.ok(

                ApiResponse.ok(
                        "Employee password reset successfully",
                        response
                )

        );

    }

}