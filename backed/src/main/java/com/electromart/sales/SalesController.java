package com.electromart.sales;

import com.electromart.billing.Pos;
import com.electromart.common.response.ApiResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/sales")
public class SalesController {

    private final SalesService service;

    public SalesController(SalesService service) {
        this.service = service;
    }

    @GetMapping
    public ApiResponse<SalesService.Page> list(

            @AuthenticationPrincipal Jwt jwt,

            @RequestParam(defaultValue = "")
            String search,

            @RequestParam(required = false)
            @DateTimeFormat(
                    iso = DateTimeFormat.ISO.DATE
            )
            LocalDate from,

            @RequestParam(required = false)
            @DateTimeFormat(
                    iso = DateTimeFormat.ISO.DATE
            )
            LocalDate to,

            @RequestParam(required = false)
            Pos.Mode mode,

            @RequestParam(defaultValue = "0")
            int page,

            @RequestParam(defaultValue = "10")
            int size
    ) {

        return ApiResponse.ok(
                "Sales loaded",

                service.list(
                        jwt,
                        search,
                        from,
                        to,
                        mode,
                        page,
                        size
                )
        );
    }

    @GetMapping("/{id}")
    public ApiResponse<Pos.Receipt> receipt(

            @AuthenticationPrincipal Jwt jwt,

            @PathVariable long id
    ) {

        return ApiResponse.ok(
                "Receipt loaded",
                service.receipt(jwt, id)
        );
    }
}