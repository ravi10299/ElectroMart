package com.electromart.purchase.dto;

import com.electromart.product.enums.ProductUnit;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record PurchaseResponse(

        Summary summary,

        String notes,

        List<Item> items

) {

    public record Summary(

            Long id,

            Long supplierId,

            String supplierName,

            String supplierCode,

            String invoiceNumber,

            LocalDate purchaseDate,

            BigDecimal subtotal,

            BigDecimal discountAmount,

            BigDecimal taxableAmount,

            BigDecimal taxAmount,

            BigDecimal grandTotal,

            BigDecimal paidAmount,

            BigDecimal dueAmount,

            String paymentStatus,

            Long createdById,

            LocalDateTime createdAt

    ) {
    }

    public record Item(

            Long id,

            Long productId,

            String productName,

            String sku,

            ProductUnit unit,

            BigDecimal quantity,

            BigDecimal unitPrice,

            BigDecimal grossAmount,

            BigDecimal discountAmount,

            BigDecimal taxableAmount,

            BigDecimal gstRate,

            BigDecimal taxAmount,

            BigDecimal lineTotal

    ) {
    }

}