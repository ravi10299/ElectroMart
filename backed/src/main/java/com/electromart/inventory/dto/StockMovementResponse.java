package com.electromart.inventory.dto;

import com.electromart.inventory.entity.StockMovement.MovementType;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record StockMovementResponse(

        Long id,

        Long productId,

        MovementType movementType,

        BigDecimal quantityChange,

        BigDecimal balanceAfter,

        String reason,

        Long purchaseId,

        String createdByName,

        LocalDateTime createdAt

) {
}