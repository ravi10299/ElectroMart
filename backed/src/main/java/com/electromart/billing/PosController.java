package com.electromart.billing;

import com.electromart.billing.Pos.*;
import com.electromart.common.response.ApiResponse;

import jakarta.validation.Valid;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/billing")
public class PosController {

    private final PosService service;

    public PosController(PosService service) {
        this.service = service;
    }


    @GetMapping("/products")
    public ApiResponse<List<ProductRow>> products(

            @AuthenticationPrincipal Jwt jwt,

            @RequestParam(defaultValue = "")
            String search

    ) {

        return ApiResponse.ok(

                "Products",

                service.products(jwt, search)
        );
    }


    @PostMapping("/preview")
    public ApiResponse<Preview> preview(

            @AuthenticationPrincipal Jwt jwt,

            @Valid
            @RequestBody Cart cart

    ) {

        return ApiResponse.ok(

                "Bill preview",

                service.preview(jwt, cart)
        );
    }


    @PostMapping("/checkout")
    public ApiResponse<Receipt> checkout(

            @AuthenticationPrincipal Jwt jwt,

            @Valid
            @RequestBody Payment payment

    ) {

        return ApiResponse.ok(

                "Bill saved",

                service.checkout(jwt, payment)
        );
    }
}