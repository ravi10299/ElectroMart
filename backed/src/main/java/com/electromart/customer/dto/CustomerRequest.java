package com.electromart.customer.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.Locale;

public record CustomerRequest(
        @NotBlank @Size(max = 120) String name,

        @NotBlank
        @Pattern(regexp = "[0-9]{10}", message = "Enter a 10-digit phone number")
        String phone,

        @Email @Size(max = 150) String email,
        @Size(max = 120) String businessName,

        @Pattern(regexp = "[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]",
                message = "Invalid GSTIN format")
        String gstin,

        @Size(max = 300) String address,

        @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2)
        BigDecimal creditLimit,

        @PositiveOrZero Long version
) {
    public CustomerRequest {
        name = clean(name);
        phone = clean(phone);
        email = clean(email);
        businessName = clean(businessName);
        gstin = clean(gstin);
        if (gstin != null) {
            gstin = gstin.toUpperCase(Locale.ROOT);
        }
        address = clean(address);
    }

    private static String clean(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }
}
