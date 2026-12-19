package com.electromart.supplier.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record SupplierResponse(

        Long id,

        String supplierCode,

        String companyName,

        String contactPerson,

        String phone,

        String email,

        String gstin,

        String pan,

        String address,

        String city,

        String state,

        String pinCode,

        BigDecimal openingBalance,

        BigDecimal creditLimit,

        int paymentTermsDays,

        boolean active,

        LocalDateTime createdAt,

        LocalDateTime updatedAt

) {
}