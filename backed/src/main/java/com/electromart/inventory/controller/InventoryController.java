package com.electromart.inventory.controller;

import com.electromart.common.response.ApiResponse;
import com.electromart.common.response.PageResponse;

import com.electromart.inventory.dto.*;
import com.electromart.inventory.service.InventoryService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/inventory")
@RequiredArgsConstructor
public class InventoryController {

    private final InventoryService inventoryService;

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<InventoryRow>>>
    getInventory(

            @AuthenticationPrincipal Jwt jwt,

            @RequestParam(name = "page", defaultValue = "0")
            int page,

            @RequestParam(name = "size", defaultValue = "10")
            int size,

            @RequestParam(name = "search", defaultValue = "")
            String search,

            @RequestParam(name = "categoryId", required = false)
            Long categoryId,

            @RequestParam(name = "status", defaultValue = "ALL")
            String status

    ) {

        return ResponseEntity.ok(

                ApiResponse.ok(

                        "Inventory fetched successfully",

                        inventoryService.getInventory(
                                jwt,
                                page,
                                size,
                                search,
                                categoryId,
                                status
                        )
                )
        );
    }


    @GetMapping("/summary")
    public ResponseEntity<ApiResponse<InventorySummary>>
    getSummary(

            @AuthenticationPrincipal Jwt jwt

    ) {

        return ResponseEntity.ok(

                ApiResponse.ok(

                        "Inventory summary fetched successfully",

                        inventoryService.getSummary(jwt)
                )
        );
    }


    @GetMapping("/{productId}/movements")
    public ResponseEntity<
            ApiResponse<PageResponse<StockMovementResponse>>>
    getMovements(

            @AuthenticationPrincipal Jwt jwt,

            @PathVariable("productId")
            Long productId,

            @RequestParam(name = "page", defaultValue = "0")
            int page,

            @RequestParam(name = "size", defaultValue = "10")
            int size

    ) {

        return ResponseEntity.ok(

                ApiResponse.ok(

                        "Stock history fetched successfully",

                        inventoryService.getMovements(
                                jwt,
                                productId,
                                page,
                                size
                        )
                )
        );
    }


    @PostMapping("/adjustments")
    public ResponseEntity<ApiResponse<StockMovementResponse>>
    adjustStock(

            @AuthenticationPrincipal Jwt jwt,

            @Valid @RequestBody StockAdjustmentRequest request

    ) {

        return ResponseEntity.ok(

                ApiResponse.ok(

                        "Stock adjustment processed successfully",

                        inventoryService.adjustStock(jwt, request)
                )
        );
    }

}