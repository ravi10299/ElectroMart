package com.electromart.purchase.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record PurchaseRequest(

        @NotNull(message = "Supplier is required")
        @Positive
        Long supplierId,

        @NotBlank(message = "Invoice number is required")
        @Size(max = 80)
        String invoiceNumber,

        @NotNull(message = "Purchase date is required")
        LocalDate purchaseDate,

        @NotNull
        @DecimalMin("0.00")
        @Digits(integer = 12, fraction = 2)
        BigDecimal paidAmount,

        @Size(max = 500)
        String notes,

        @NotEmpty(message = "At least one product is required")
        @Size(max = 100)
        List<@NotNull @Valid Item> items

) {

    public record Item(

            @NotNull
            @Positive
            Long productId,

            @NotNull
            @DecimalMin("0.001")
            @Digits(integer = 9, fraction = 3)
            BigDecimal quantity,

            @NotNull
            @DecimalMin("0.00")
            @Digits(integer = 10, fraction = 2)
            BigDecimal unitPrice,

            @NotNull
            @DecimalMin("0.00")
            @Digits(integer = 12, fraction = 2)
            BigDecimal discountAmount,

            @NotNull
            @DecimalMin("0.00")
            @DecimalMax("100.00")
            @Digits(integer = 3, fraction = 2)
            BigDecimal gstRate

    ) {
    }

}