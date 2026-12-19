package com.electromart.inventory.dto;

import com.electromart.inventory.entity.StockMovement.MovementType;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.UUID;

public record StockAdjustmentRequest(

        @NotNull(message = "Product is required")
        @Positive
        Long productId,

        @NotNull(message = "Movement type is required")
        MovementType movementType,

        @NotNull(message = "Quantity is required")
        @DecimalMin("0.001")
        @Digits(integer = 9, fraction = 3)
        BigDecimal quantity,

        @NotBlank(message = "Adjustment reason is required")
        @Size(max = 250)
        String reason,

        @NotNull(message = "Request ID is required")
        UUID requestId

) {
}