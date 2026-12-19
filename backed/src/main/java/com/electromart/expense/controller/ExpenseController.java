package com.electromart.expense.controller;

import com.electromart.common.response.ApiResponse;

import com.electromart.expense.dto.ExpenseDto.*;

import com.electromart.expense.service.ExpenseService;

import jakarta.validation.Valid;

import org.springframework.security.core.annotation.AuthenticationPrincipal;

import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/expenses")
public class ExpenseController {

    private final ExpenseService service;

    public ExpenseController(ExpenseService service) {
        this.service = service;
    }

    @GetMapping
    public ApiResponse<Report> list(

            @AuthenticationPrincipal Jwt jwt,

            @RequestParam LocalDate month
    ) {

        return ApiResponse.ok(
                "Expenses",
                service.list(jwt, month)
        );
    }

    @PostMapping
    public ApiResponse<Boolean> add(

            @AuthenticationPrincipal Jwt jwt,

            @Valid
            @RequestBody Form form
    ) {

        return ApiResponse.ok(
                "Saved",
                service.add(jwt, form)
        );
    }

    @PostMapping("/{id}/cancel")
    public ApiResponse<Boolean> cancel(

            @AuthenticationPrincipal Jwt jwt,

            @PathVariable long id,

            @Valid
            @RequestBody Cancel form
    ) {

        return ApiResponse.ok(
                "Cancelled",
                service.cancel(jwt, id, form)
        );
    }
}