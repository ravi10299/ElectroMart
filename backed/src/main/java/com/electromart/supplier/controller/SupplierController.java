package com.electromart.supplier.controller;

import com.electromart.common.response.ApiResponse;
import com.electromart.common.response.PageResponse;

import com.electromart.supplier.dto.SupplierRequest;
import com.electromart.supplier.dto.SupplierResponse;
import com.electromart.supplier.dto.SupplierStatusRequest;

import com.electromart.supplier.service.SupplierService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/suppliers")
@RequiredArgsConstructor
public class SupplierController {

    private final SupplierService supplierService;


    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<SupplierResponse>>>
    getSuppliers(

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
            String search,

            @RequestParam(
                    name = "active",
                    required = false
            )
            Boolean active

    ) {

        return ResponseEntity.ok(

                ApiResponse.ok(

                        "Suppliers fetched successfully",

                        supplierService.getSuppliers(
                                jwt,
                                page,
                                size,
                                search,
                                active
                        )

                )
        );
    }


    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<SupplierResponse>>
    getSupplier(

            @AuthenticationPrincipal Jwt jwt,

            @PathVariable("id") Long id

    ) {

        return ResponseEntity.ok(

                ApiResponse.ok(

                        "Supplier fetched successfully",

                        supplierService.getSupplier(jwt, id)

                )
        );
    }


    @PostMapping
    public ResponseEntity<ApiResponse<SupplierResponse>>
    createSupplier(

            @AuthenticationPrincipal Jwt jwt,

            @Valid @RequestBody SupplierRequest request

    ) {

        return ResponseEntity

                .status(HttpStatus.CREATED)

                .body(

                        ApiResponse.ok(

                                "Supplier created successfully",

                                supplierService.createSupplier(
                                        jwt,
                                        request
                                )

                        )
                );
    }


    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<SupplierResponse>>
    updateSupplier(

            @AuthenticationPrincipal Jwt jwt,

            @PathVariable("id") Long id,

            @Valid @RequestBody SupplierRequest request

    ) {

        return ResponseEntity.ok(

                ApiResponse.ok(

                        "Supplier updated successfully",

                        supplierService.updateSupplier(
                                jwt,
                                id,
                                request
                        )

                )
        );
    }


    @PatchMapping("/{id}/status")
    public ResponseEntity<ApiResponse<SupplierResponse>>
    updateStatus(

            @AuthenticationPrincipal Jwt jwt,

            @PathVariable("id") Long id,

            @Valid @RequestBody SupplierStatusRequest request

    ) {

        return ResponseEntity.ok(

                ApiResponse.ok(

                        "Supplier status updated successfully",

                        supplierService.updateStatus(
                                jwt,
                                id,
                                request
                        )

                )
        );
    }

}