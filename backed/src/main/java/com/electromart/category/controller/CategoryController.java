package com.electromart.category.controller;

import com.electromart.category.dto.CategoryRequest;
import com.electromart.category.dto.CategoryResponse;
import com.electromart.category.dto.CategoryStatusRequest;

import com.electromart.category.service.CategoryService;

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
@RequestMapping("/api/v1/categories")
@RequiredArgsConstructor
public class CategoryController {

    private final CategoryService categoryService;


    // Get Categories

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<CategoryResponse>>>
    getCategories(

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

        PageResponse<CategoryResponse> response =
                categoryService.getCategories(
                        jwt,
                        page,
                        size,
                        search
                );

        return ResponseEntity.ok(

                ApiResponse.ok(
                        "Categories fetched successfully",
                        response
                )

        );

    }


    // Create Category

    @PostMapping
    public ResponseEntity<ApiResponse<CategoryResponse>>
    createCategory(

            @AuthenticationPrincipal Jwt jwt,

            @Valid @RequestBody CategoryRequest request

    ) {

        CategoryResponse response =
                categoryService.createCategory(jwt, request);

        return ResponseEntity

                .status(HttpStatus.CREATED)

                .body(

                        ApiResponse.ok(
                                "Category created successfully",
                                response
                        )

                );

    }


    // Update Category

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<CategoryResponse>>
    updateCategory(

            @AuthenticationPrincipal Jwt jwt,

            @PathVariable("id") Long id,

            @Valid @RequestBody CategoryRequest request

    ) {

        CategoryResponse response =
                categoryService.updateCategory(
                        jwt,
                        id,
                        request
                );

        return ResponseEntity.ok(

                ApiResponse.ok(
                        "Category updated successfully",
                        response
                )

        );

    }


    // Update Status

    @PatchMapping("/{id}/status")
    public ResponseEntity<ApiResponse<CategoryResponse>>
    updateStatus(

            @AuthenticationPrincipal Jwt jwt,

            @PathVariable("id") Long id,

            @Valid @RequestBody CategoryStatusRequest request

    ) {

        CategoryResponse response =
                categoryService.updateStatus(
                        jwt,
                        id,
                        request
                );

        return ResponseEntity.ok(

                ApiResponse.ok(
                        "Category status updated successfully",
                        response
                )

        );

    }

}