package com.electromart.common.controller;

import com.electromart.common.exception.ResourceNotFoundException;
import com.electromart.common.response.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1")
public class TestController {

    @GetMapping("/hello")
    public ResponseEntity<ApiResponse<Map<String, String>>> hello() {

        Map<String, String> data = Map.of(
                "application", "ElectroMart",
                "status", "success"
        );

        return ResponseEntity.ok(
                ApiResponse.ok("Welcome to ElectroMart", data)
        );
    }

    @GetMapping("/test-error")
    public ResponseEntity<ApiResponse<Void>> testError() {

        throw new ResourceNotFoundException(
                "Requested resource not found"
        );
    }
}