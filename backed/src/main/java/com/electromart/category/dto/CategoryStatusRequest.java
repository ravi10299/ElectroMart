package com.electromart.category.dto;

import jakarta.validation.constraints.NotNull;

public record CategoryStatusRequest(

        @NotNull(message = "Category status is required")
        Boolean active

) {
}