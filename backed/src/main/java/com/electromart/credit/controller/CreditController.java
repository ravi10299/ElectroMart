package com.electromart.credit.controller;

import com.electromart.common.response.ApiResponse;

import com.electromart.credit.dto.CreditDto.*;

import com.electromart.credit.service.CreditService;

import jakarta.validation.Valid;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/credit")
public class CreditController {

    private final CreditService service;

    public CreditController(CreditService service) {
        this.service = service;
    }

    @GetMapping
    public ApiResponse<List<Account>> search(

            @AuthenticationPrincipal Jwt jwt,

            @RequestParam(defaultValue = "")
            String search,

            @RequestParam(defaultValue = "0")
            int page
    ) {

        return ApiResponse.ok(
                "Accounts",
                service.search(jwt, search, page)
        );
    }

    @GetMapping("/{id}")
    public ApiResponse<Ledger> ledger(

            @AuthenticationPrincipal Jwt jwt,

            @PathVariable long id
    ) {

        return ApiResponse.ok(
                "Ledger",
                service.ledger(jwt, id)
        );
    }

    @PostMapping("/{id}/payments")
    public ApiResponse<Ledger> pay(

            @AuthenticationPrincipal Jwt jwt,

            @PathVariable long id,

            @Valid
            @RequestBody Payment payment
    ) {

        return ApiResponse.ok(
                "Payment recorded",
                service.collect(jwt, id, payment)
        );
    }
}