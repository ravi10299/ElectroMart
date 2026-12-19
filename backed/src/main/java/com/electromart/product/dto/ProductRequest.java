package com.electromart.product.dto;

import com.electromart.product.enums.ProductUnit;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public record ProductRequest(

        @NotBlank(message = "Product name is required")
        @Size(max = 150)
        String name,

        @NotBlank(message = "SKU is required")
        @Pattern(
                regexp = "^[A-Za-z0-9][A-Za-z0-9._-]{0,59}$",
                message = "Invalid SKU format"
        )
        String sku,

        @Size(max = 64)
        String barcode,

        @Size(max = 100)
        String modelNumber,

        @Size(max = 500)
        String description,

        @NotNull(message = "Category is required")
        @Positive
        Long categoryId,

        @Positive
        Long brandId,

        @Pattern(
                regexp = "^(?:[0-9]{4}|[0-9]{6}|[0-9]{8})?$",
                message = "HSN must contain 4, 6 or 8 digits"
        )
        String hsnCode,

        @NotNull
        @DecimalMin("0.00")
        @DecimalMax("100.00")
        @Digits(integer = 3, fraction = 2)
        BigDecimal gstRate,

        @NotNull
        @DecimalMin("0.00")
        @Digits(integer = 10, fraction = 2)
        BigDecimal purchasePrice,

        @NotNull
        @DecimalMin("0.00")
        @Digits(integer = 10, fraction = 2)
        BigDecimal retailPrice,

        @NotNull
        @DecimalMin("0.00")
        @Digits(integer = 10, fraction = 2)
        BigDecimal wholesalePrice,

        @NotNull
        @DecimalMin("0.00")
        @Digits(integer = 10, fraction = 2)
        BigDecimal mrp,

        @NotNull(message = "Product unit is required")
        ProductUnit unit,

        @NotNull
        @DecimalMin("0.000")
        @Digits(integer = 9, fraction = 3)
        BigDecimal lowStockLimit,

        @NotNull
        @Min(0)
        @Max(1200)
        Integer warrantyMonths

) {
}