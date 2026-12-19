package com.electromart.shop.mapper;

import com.electromart.shop.dto.ShopResponse;
import com.electromart.shop.dto.ShopUpdateRequest;
import com.electromart.shop.entity.Shop;

import org.springframework.stereotype.Component;

import java.util.Locale;

@Component
public class ShopMapper {

    public ShopResponse toResponse(Shop shop) {

        return new ShopResponse(

                shop.getId(),

                shop.getShopCode(),

                shop.getShopName(),

                shop.getOwnerName(),

                shop.getEmail(),

                shop.getPhone(),

                shop.getGstin(),

                shop.getAddress(),

                shop.getCity(),

                shop.getState(),

                shop.getPinCode(),

                shop.isActive(),

                shop.getCreatedAt(),

                shop.getUpdatedAt()

        );
    }

    public void updateEntity(
            Shop shop,
            ShopUpdateRequest request) {

        shop.setShopName(
                request.shopName().trim()
        );

        shop.setOwnerName(
                request.ownerName().trim()
        );

        String email = normalize(request.email());

        shop.setEmail(
                email == null
                        ? null
                        : email.toLowerCase(Locale.ROOT)
        );

        shop.setPhone(normalize(request.phone()));

        String gstin = normalize(request.gstin());

        shop.setGstin(
                gstin == null
                        ? null
                        : gstin.toUpperCase(Locale.ROOT)
        );

        shop.setAddress(normalize(request.address()));

        shop.setCity(normalize(request.city()));

        shop.setState(normalize(request.state()));

        shop.setPinCode(normalize(request.pinCode()));
    }

    private String normalize(String value) {

        if (value == null || value.isBlank()) {

            return null;

        }

        return value.trim();
    }

}