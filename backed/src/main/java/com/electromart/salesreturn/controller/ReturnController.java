package com.electromart.salesreturn.controller;

import com.electromart.common.response.ApiResponse;

import com.electromart.salesreturn.dto.ReturnDto.*;

import com.electromart.salesreturn.service.ReturnService;

import jakarta.validation.Valid;

import org.springframework.security.core.annotation.AuthenticationPrincipal;

import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/returns")
public class ReturnController {

    private final ReturnService service;

    public ReturnController(ReturnService service) {
        this.service = service;
    }

    @GetMapping("/{id}")
    public ApiResponse<Detail> detail(

            @AuthenticationPrincipal Jwt jwt,

            @PathVariable long id
    ) {

        return ApiResponse.ok(
                "Bill",
                service.detail(jwt, id)
        );
    }

    @PostMapping("/{id}/preview")
    public ApiResponse<Quote> preview(

            @AuthenticationPrincipal Jwt jwt,

            @PathVariable long id,

            @Valid
            @RequestBody Form form
    ) {

        return ApiResponse.ok(
                "Preview",
                service.preview(jwt, id, form)
        );
    }

    @PostMapping("/{id}")
    public ApiResponse<Detail> save(

            @AuthenticationPrincipal Jwt jwt,

            @PathVariable long id,

            @RequestParam long revision,

            @Valid
            @RequestBody Form form
    ) {

        return ApiResponse.ok(
                "Return recorded",
                service.save(jwt, id, revision, form)
        );
    }
}