package com.electromart.customer.dto;

import com.electromart.customer.entity.Customer;
import java.math.BigDecimal;

public record CustomerResponse(
        Long id,
        String name,
        String phone,
        String email,
        String businessName,
        String gstin,
        String address,
        BigDecimal creditLimit,
        boolean active,
        long version
) {
    public static CustomerResponse from(Customer customer) {
        return new CustomerResponse(
                customer.getId(), customer.getName(), customer.getPhone(),
                customer.getEmail(), customer.getBusinessName(), customer.getGstin(),
                customer.getAddress(), customer.getCreditLimit(),
                customer.isActive(), customer.getVersion()
        );
    }
}
