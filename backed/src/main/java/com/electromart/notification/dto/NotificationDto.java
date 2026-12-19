package com.electromart.notification.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record NotificationDto(

        int unread,

        List<Item> items

) {

    public record Item(

            String key,

            String kind,

            String title,

            String code,

            BigDecimal value,

            String unit,

            BigDecimal threshold,

            LocalDate billedOn,

            boolean seen

    ) {}

    public record ReadRequest(

            @NotEmpty
            @Size(max = 50)
            List<
                    @NotBlank
                    @Size(max = 160)
                            String
                    > keys

    ) {}
}