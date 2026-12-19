package com.electromart.supplier.mapper;

import com.electromart.supplier.dto.SupplierRequest;
import com.electromart.supplier.dto.SupplierResponse;
import com.electromart.supplier.entity.Supplier;

import org.springframework.stereotype.Component;

import java.util.Locale;

@Component
public class SupplierMapper {

    public SupplierResponse toResponse(Supplier supplier) {

        return new SupplierResponse(

                supplier.getId(),

                supplier.getSupplierCode(),

                supplier.getCompanyName(),

                supplier.getContactPerson(),

                supplier.getPhone(),

                supplier.getEmail(),

                supplier.getGstin(),

                supplier.getPan(),

                supplier.getAddress(),

                supplier.getCity(),

                supplier.getState(),

                supplier.getPinCode(),

                supplier.getOpeningBalance(),

                supplier.getCreditLimit(),

                supplier.getPaymentTermsDays(),

                supplier.isActive(),

                supplier.getCreatedAt(),

                supplier.getUpdatedAt()

        );
    }

    public void updateEntity(
            Supplier supplier,
            SupplierRequest request
    ) {

        supplier.setCompanyName(
                request.companyName().trim()
        );

        supplier.setContactPerson(
                normalize(request.contactPerson())
        );

        supplier.setPhone(
                normalize(request.phone())
        );

        String email = normalize(request.email());

        supplier.setEmail(
                email == null
                        ? null
                        : email.toLowerCase(Locale.ROOT)
        );

        String gstin = normalize(request.gstin());

        supplier.setGstin(
                gstin == null
                        ? null
                        : gstin.toUpperCase(Locale.ROOT)
        );

        String pan = normalize(request.pan());

        supplier.setPan(
                pan == null
                        ? null
                        : pan.toUpperCase(Locale.ROOT)
        );

        supplier.setAddress(
                normalize(request.address())
        );

        supplier.setCity(
                normalize(request.city())
        );

        supplier.setState(
                normalize(request.state())
        );

        supplier.setPinCode(
                normalize(request.pinCode())
        );

        supplier.setCreditLimit(
                request.creditLimit()
        );

        supplier.setPaymentTermsDays(
                request.paymentTermsDays()
        );
    }

    private String normalize(String value) {

        if (value == null || value.isBlank()) {
            return null;
        }

        return value.trim();
    }

}