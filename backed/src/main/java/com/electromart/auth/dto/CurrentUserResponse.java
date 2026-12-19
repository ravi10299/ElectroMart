package com.electromart.auth.dto;

import com.electromart.user.enums.Role;

public record CurrentUserResponse(

        Long userId,

        String fullName,

        String email,

        Role role,

        Long shopId,

        String shopCode,

        String shopName

) {
}