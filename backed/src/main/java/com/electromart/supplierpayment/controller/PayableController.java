package com.electromart.supplierpayment.controller;

import com.electromart.common.response.ApiResponse;
import com.electromart.supplierpayment.dto.PayableDto.*;
import com.electromart.supplierpayment.service.PayableService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/supplier-payments")
public class PayableController {
    private final PayableService service;
    public PayableController(PayableService service) { this.service=service; }

    @GetMapping
    public ApiResponse<Book> book(@AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.ok("Supplier ledger",service.book(jwt));
    }

    @PostMapping("/invoices")
    public ApiResponse<Boolean> open(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody Open form) {
        return ApiResponse.ok("Invoice registered",service.open(jwt,form));
    }

    @PostMapping
    public ApiResponse<Receipt> pay(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody Pay form) {
        return ApiResponse.ok("Payment recorded",service.pay(jwt,form));
    }
}