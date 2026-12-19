package com.electromart.shop.dto;

import java.time.LocalDateTime;

public record ShopResponse(

        Long shopId,

        String shopCode,

        String shopName,

        String ownerName,

        String email,

        String phone,

        String gstin,

        String address,

        String city,

        String state,

        String pinCode,

        boolean active,

        LocalDateTime createdAt,

        LocalDateTime updatedAt

) {
}