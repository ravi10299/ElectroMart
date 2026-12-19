package com.electromart.report.controller;

import com.electromart.common.response.ApiResponse;

import com.electromart.report.dto.ReportDto.Result;

import com.electromart.report.service.ReportService;

import org.springframework.format.annotation.DateTimeFormat;

import org.springframework.security.core.annotation.AuthenticationPrincipal;

import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/reports")
public class ReportController {

    private final ReportService service;

    public ReportController(ReportService service) {

        this.service = service;
    }

    @GetMapping
    public ApiResponse<Result> load(

            @AuthenticationPrincipal Jwt jwt,

            @RequestParam
            @DateTimeFormat(
                    iso = DateTimeFormat.ISO.DATE
            )
            LocalDate from,

            @RequestParam
            @DateTimeFormat(
                    iso = DateTimeFormat.ISO.DATE
            )
            LocalDate to
    ) {

        return ApiResponse.ok(

                "Reports",

                service.load(
                        jwt,
                        from,
                        to
                )
        );
    }
}