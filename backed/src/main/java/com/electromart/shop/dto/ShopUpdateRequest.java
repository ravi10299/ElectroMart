package com.electromart.shop.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ShopUpdateRequest(

        @NotBlank(message = "Shop name is required")
        @Size(max = 150)
        String shopName,

        @NotBlank(message = "Owner name is required")
        @Size(max = 100)
        String ownerName,

        @Email(message = "Invalid email address")
        @Size(max = 150)
        String email,

        @Size(max = 20)
        String phone,

        @Pattern(
                regexp = "(?i)^(?:[A-Z0-9]{15})?$",
                message = "GSTIN must contain 15 alphanumeric characters"
        )
        String gstin,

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
        String pinCode

) {
}