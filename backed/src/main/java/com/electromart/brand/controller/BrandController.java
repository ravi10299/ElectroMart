package com.electromart.brand.controller;

import com.electromart.brand.dto.BrandRequest;
import com.electromart.brand.dto.BrandResponse;
import com.electromart.brand.dto.BrandStatusRequest;

import com.electromart.brand.service.BrandService;

import com.electromart.common.response.ApiResponse;
import com.electromart.common.response.PageResponse;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/brands")
@RequiredArgsConstructor
public class BrandController {

    private final BrandService brandService;


    // Get Brands

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<BrandResponse>>>
    getBrands(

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

        PageResponse<BrandResponse> response =
                brandService.getBrands(
                        jwt,
                        page,
                        size,
                        search
                );

        return ResponseEntity.ok(

                ApiResponse.ok(
                        "Brands fetched successfully",
                        response
                )

        );

    }


    // Create Brand

    @PostMapping
    public ResponseEntity<ApiResponse<BrandResponse>>
    createBrand(

            @AuthenticationPrincipal Jwt jwt,

            @Valid @RequestBody BrandRequest request

    ) {

        BrandResponse response =
                brandService.createBrand(jwt, request);

        return ResponseEntity

                .status(HttpStatus.CREATED)

                .body(

                        ApiResponse.ok(
                                "Brand created successfully",
                                response
                        )

                );

    }


    // Update Brand

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<BrandResponse>>
    updateBrand(

            @AuthenticationPrincipal Jwt jwt,

            @PathVariable("id") Long id,

            @Valid @RequestBody BrandRequest request

    ) {

        BrandResponse response =
                brandService.updateBrand(
                        jwt,
                        id,
                        request
                );

        return ResponseEntity.ok(

                ApiResponse.ok(
                        "Brand updated successfully",
                        response
                )

        );

    }


    // Update Brand Status

    @PatchMapping("/{id}/status")
    public ResponseEntity<ApiResponse<BrandResponse>>
    updateStatus(

            @AuthenticationPrincipal Jwt jwt,

            @PathVariable("id") Long id,

            @Valid @RequestBody BrandStatusRequest request

    ) {

        BrandResponse response =
                brandService.updateStatus(
                        jwt,
                        id,
                        request
                );

        return ResponseEntity.ok(

                ApiResponse.ok(
                        "Brand status updated successfully",
                        response
                )

        );

    }

}