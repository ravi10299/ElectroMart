package com.electromart.auth.dto;

public record LoginResponse(

        String accessToken,

        String tokenType,

        long expiresIn,

        CurrentUserResponse user

) {
}