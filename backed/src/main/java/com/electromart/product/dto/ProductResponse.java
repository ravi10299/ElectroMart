package com.electromart.product.dto;

import com.electromart.product.enums.ProductUnit;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record ProductResponse(

        Long id,

        String name,

        String sku,

        String barcode,

        String modelNumber,

        String description,

        Long categoryId,

        String categoryName,

        Long brandId,

        String brandName,

        String hsnCode,

        BigDecimal gstRate,

        BigDecimal purchasePrice,

        BigDecimal retailPrice,

        BigDecimal wholesalePrice,

        BigDecimal mrp,

        ProductUnit unit,

        BigDecimal lowStockLimit,

        int warrantyMonths,

        boolean active,

        LocalDateTime createdAt,

        LocalDateTime updatedAt

) {
}