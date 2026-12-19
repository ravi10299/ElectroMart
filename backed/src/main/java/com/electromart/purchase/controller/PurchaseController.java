package com.electromart.purchase.controller;

import com.electromart.common.response.ApiResponse;
import com.electromart.common.response.PageResponse;

import com.electromart.purchase.dto.PurchaseRequest;
import com.electromart.purchase.dto.PurchaseResponse;
import com.electromart.purchase.service.PurchaseService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/purchases")
@RequiredArgsConstructor
public class PurchaseController {

    private final PurchaseService purchaseService;

    @GetMapping
    public ResponseEntity<
            ApiResponse<PageResponse<PurchaseResponse.Summary>>>
    getPurchases(

            @AuthenticationPrincipal Jwt jwt,

            @RequestParam(name = "page", defaultValue = "0")
            int page,

            @RequestParam(name = "size", defaultValue = "10")
            int size,

            @RequestParam(name = "search", defaultValue = "")
            String search

    ) {

        return ResponseEntity.ok(

                ApiResponse.ok(

                        "Purchases fetched successfully",

                        purchaseService.getPurchases(
                                jwt,
                                page,
                                size,
                                search
                        )

                )
        );
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<PurchaseResponse>>
    getPurchase(

            @AuthenticationPrincipal Jwt jwt,

            @PathVariable("id") Long id

    ) {

        return ResponseEntity.ok(

                ApiResponse.ok(

                        "Purchase fetched successfully",

                        purchaseService.getPurchase(jwt, id)

                )
        );
    }

    @PostMapping
    public ResponseEntity<ApiResponse<PurchaseResponse>>
    createPurchase(

            @AuthenticationPrincipal Jwt jwt,

            @Valid @RequestBody PurchaseRequest request

    ) {

        return ResponseEntity

                .status(HttpStatus.CREATED)

                .body(

                        ApiResponse.ok(

                                "Purchase created and stock updated successfully",

                                purchaseService.createPurchase(
                                        jwt,
                                        request
                                )

                        )
                );
    }

}