package com.electromart.brand.dto;

import java.time.LocalDateTime;

public record BrandResponse(

        Long id,

        String name,

        String description,

        boolean active,

        LocalDateTime createdAt,

        LocalDateTime updatedAt

) {
}