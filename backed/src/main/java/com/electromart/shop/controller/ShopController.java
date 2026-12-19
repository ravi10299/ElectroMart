package com.electromart.shop.controller;

import com.electromart.common.response.ApiResponse;

import com.electromart.shop.dto.ShopResponse;
import com.electromart.shop.dto.ShopUpdateRequest;
import com.electromart.shop.service.ShopService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/shops")
@RequiredArgsConstructor
public class ShopController {

    private final ShopService shopService;


    // Get current shop

    @GetMapping("/me")
    public ResponseEntity<ApiResponse<ShopResponse>>
    getCurrentShop(

            @AuthenticationPrincipal Jwt jwt) {

        ShopResponse response =
                shopService.getCurrentShop(jwt);

        return ResponseEntity.ok(

                ApiResponse.ok(
                        "Shop details fetched successfully",
                        response
                )

        );
    }


    // Update current shop

    @PutMapping("/me")
    public ResponseEntity<ApiResponse<ShopResponse>>
    updateCurrentShop(

            @AuthenticationPrincipal Jwt jwt,

            @Valid @RequestBody ShopUpdateRequest request) {

        ShopResponse response =
                shopService.updateCurrentShop(jwt, request);

        return ResponseEntity.ok(

                ApiResponse.ok(
                        "Shop details updated successfully",
                        response
                )

        );
    }

}