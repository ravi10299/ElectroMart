package com.electromart.customer.controller;

import com.electromart.common.response.ApiResponse;
import com.electromart.common.response.PageResponse;
import com.electromart.customer.dto.CustomerRequest;
import com.electromart.customer.dto.CustomerResponse;
import com.electromart.customer.dto.CustomerStatusRequest;
import com.electromart.customer.service.CustomerService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/customers")
public class CustomerController {

    private final CustomerService service;

    public CustomerController(CustomerService service) {
        this.service = service;
    }

    @GetMapping
    public ApiResponse<PageResponse<CustomerResponse>> list(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "") String search,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok("Customers loaded.", service.list(jwt, search, active, page, size));
    }

    @GetMapping("/{id}")
    public ApiResponse<CustomerResponse> get(@AuthenticationPrincipal Jwt jwt,
                                             @PathVariable Long id) {
        return ApiResponse.ok("Customer loaded.", service.get(jwt, id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<CustomerResponse> create(@AuthenticationPrincipal Jwt jwt,
                                                @Valid @RequestBody CustomerRequest request) {
        return ApiResponse.ok("Customer created.", service.create(jwt, request));
    }

    @PutMapping("/{id}")
    public ApiResponse<CustomerResponse> update(@AuthenticationPrincipal Jwt jwt,
                                                @PathVariable Long id,
                                                @Valid @RequestBody CustomerRequest request) {
        return ApiResponse.ok("Customer updated.", service.update(jwt, id, request));
    }

    @PatchMapping("/{id}/status")
    public ApiResponse<CustomerResponse> status(@AuthenticationPrincipal Jwt jwt,
                                                @PathVariable Long id,
                                                @Valid @RequestBody CustomerStatusRequest request) {
        return ApiResponse.ok("Status updated.", service.setStatus(jwt, id, request));
    }
}
