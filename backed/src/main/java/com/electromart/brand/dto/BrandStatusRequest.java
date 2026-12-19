package com.electromart.brand.dto;

import jakarta.validation.constraints.NotNull;

public record BrandStatusRequest(

        @NotNull(message = "Brand status is required")
        Boolean active

) {
}