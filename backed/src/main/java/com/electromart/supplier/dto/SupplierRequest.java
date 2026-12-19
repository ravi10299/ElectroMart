package com.electromart.supplier.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public record SupplierRequest(

        @NotBlank(message = "Supplier code is required")
        @Pattern(
                regexp = "^[A-Za-z0-9][A-Za-z0-9-]{2,29}$",
                message = "Supplier code must contain 3 to 30 letters, numbers or hyphens"
        )
        String supplierCode,

        @NotBlank(message = "Company name is required")
        @Size(max = 150)
        String companyName,

        @Size(max = 100)
        String contactPerson,

        @Size(max = 20)
        String phone,

        @Email(message = "Invalid email address")
        @Size(max = 150)
        String email,

        @Pattern(
                regexp = "(?i)^(?:[A-Z0-9]{15})?$",
                message = "GSTIN must contain 15 alphanumeric characters"
        )
        String gstin,

        @Pattern(
                regexp = "(?i)^(?:[A-Z]{5}[0-9]{4}[A-Z])?$",
                message = "Invalid PAN format"
        )
        String pan,

        @Size(max = 255)
        String address,

        @Size(max = 100)
        String city,

        @Size(max = 100)
        String state,

        @Pattern(
                regexp = "^(?:[0-9]{6})?$",
                message = "PIN code must contain 6 digits"
        )
        String pinCode,

        @NotNull(message = "Opening balance is required")
        @DecimalMin("0.00")
        @Digits(integer = 10, fraction = 2)
        BigDecimal openingBalance,

        @DecimalMin("0.00")
        @Digits(integer = 10, fraction = 2)
        BigDecimal creditLimit,

        @NotNull(message = "Payment terms are required")
        @Min(0)
        @Max(365)
        Integer paymentTermsDays

) {
}