package com.electromart.auth.dto;

import com.electromart.user.enums.Role;

public record RegisterResponse(

        Long shopId,

        String shopCode,

        String shopName,

        Long userId,

        String fullName,

        String email,

        Role role

) {
}