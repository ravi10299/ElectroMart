package com.electromart.product.dto;

import jakarta.validation.constraints.NotNull;

public record ProductStatusRequest(

        @NotNull(message = "Product status is required")
        Boolean active

) {
}