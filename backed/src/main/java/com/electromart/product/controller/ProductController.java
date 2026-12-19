package com.electromart.product.controller;

import com.electromart.common.response.ApiResponse;
import com.electromart.common.response.PageResponse;

import com.electromart.product.dto.*;
import com.electromart.product.service.ProductService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/products")
@RequiredArgsConstructor
public class ProductController {

    private final ProductService productService;


    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<ProductResponse>>>
    getProducts(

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
                    name = "categoryId",
                    required = false
            )
            Long categoryId,

            @RequestParam(
                    name = "brandId",
                    required = false
            )
            Long brandId,

            @RequestParam(
                    name = "active",
                    required = false
            )
            Boolean active

    ) {

        return ResponseEntity.ok(

                ApiResponse.ok(

                        "Products fetched successfully",

                        productService.getProducts(
                                jwt,
                                page,
                                size,
                                search,
                                categoryId,
                                brandId,
                                active
                        )

                )

        );
    }


    @GetMapping("/options")
    public ResponseEntity<ApiResponse<ProductOptionsResponse>>
    getOptions(

            @AuthenticationPrincipal Jwt jwt

    ) {

        return ResponseEntity.ok(

                ApiResponse.ok(

                        "Product options fetched successfully",

                        productService.getOptions(jwt)

                )

        );
    }


    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<ProductResponse>>
    getProduct(

            @AuthenticationPrincipal Jwt jwt,

            @PathVariable("id") Long id

    ) {

        return ResponseEntity.ok(

                ApiResponse.ok(

                        "Product fetched successfully",

                        productService.getProduct(jwt, id)

                )

        );
    }


    @PostMapping
    public ResponseEntity<ApiResponse<ProductResponse>>
    createProduct(

            @AuthenticationPrincipal Jwt jwt,

            @Valid @RequestBody ProductRequest request

    ) {

        return ResponseEntity

                .status(HttpStatus.CREATED)

                .body(

                        ApiResponse.ok(

                                "Product created successfully",

                                productService.createProduct(
                                        jwt,
                                        request
                                )

                        )

                );
    }


    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<ProductResponse>>
    updateProduct(

            @AuthenticationPrincipal Jwt jwt,

            @PathVariable("id") Long id,

            @Valid @RequestBody ProductRequest request

    ) {

        return ResponseEntity.ok(

                ApiResponse.ok(

                        "Product updated successfully",

                        productService.updateProduct(
                                jwt,
                                id,
                                request
                        )

                )

        );
    }


    @PatchMapping("/{id}/status")
    public ResponseEntity<ApiResponse<ProductResponse>>
    updateStatus(

            @AuthenticationPrincipal Jwt jwt,

            @PathVariable("id") Long id,

            @Valid @RequestBody ProductStatusRequest request

    ) {

        return ResponseEntity.ok(

                ApiResponse.ok(

                        "Product status updated successfully",

                        productService.updateStatus(
                                jwt,
                                id,
                                request
                        )

                )

        );
    }

}