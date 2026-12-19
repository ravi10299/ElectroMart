package com.electromart.inventory.dto;

import com.electromart.product.enums.ProductUnit;

import java.math.BigDecimal;

public record InventoryRow(

        Long productId,

        String productName,

        String sku,

        Long categoryId,

        String categoryName,

        ProductUnit unit,

        boolean productActive,

        BigDecimal quantity,

        BigDecimal lowStockLimit,

        String stockStatus

) {
}