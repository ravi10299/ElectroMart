package com.electromart.customer.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

public record CustomerStatusRequest(
        @NotNull Boolean active,
        @NotNull @PositiveOrZero Long version
) {}
