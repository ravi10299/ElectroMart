package com.electromart.supplier.dto;

import jakarta.validation.constraints.NotNull;

public record SupplierStatusRequest(

        @NotNull(message = "Supplier status is required")
        Boolean active

) {
}