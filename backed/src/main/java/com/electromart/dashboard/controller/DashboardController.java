package com.electromart.dashboard.controller;

import com.electromart.common.response.ApiResponse;
import com.electromart.dashboard.dto.DashboardDto;
import com.electromart.dashboard.service.DashboardService;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/dashboard")
public class DashboardController {

    private final DashboardService service;

    public DashboardController(
            DashboardService service
    ) {
        this.service = service;
    }

    @GetMapping
    public ApiResponse<DashboardDto> load(
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ApiResponse.ok(
                "Dashboard",
                service.load(jwt)
        );
    }
}