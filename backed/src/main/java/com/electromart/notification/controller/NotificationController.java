package com.electromart.notification.controller;

import com.electromart.common.response.ApiResponse;
import com.electromart.notification.dto.NotificationDto;
import com.electromart.notification.service.NotificationService;

import jakarta.validation.Valid;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private final NotificationService service;

    public NotificationController(
            NotificationService service
    ) {
        this.service = service;
    }

    @GetMapping
    public ApiResponse<NotificationDto> load(

            @AuthenticationPrincipal Jwt jwt,

            @RequestParam(
                    name = "summary",
                    defaultValue = "false"
            )
            boolean summary

    ) {

        return ApiResponse.ok(
                "Notifications",
                service.load(jwt, summary)
        );
    }

    @PostMapping("/read")
    public ApiResponse<NotificationDto> mark(

            @AuthenticationPrincipal Jwt jwt,

            @Valid
            @RequestBody
            NotificationDto.ReadRequest request

    ) {

        return ApiResponse.ok(
                "Notifications",
                service.mark(
                        jwt,
                        request.keys()
                )
        );
    }
}