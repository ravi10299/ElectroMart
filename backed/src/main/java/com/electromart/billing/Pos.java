package com.electromart.billing;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public final class Pos {

    private Pos() {
    }

    public enum Mode {

        CASH,
        UPI,
        CARD,
        CREDIT
    }

    public record Item(

            @NotNull
            @Positive
            Long productId,

            @NotNull
            @Positive
            @Digits(integer = 9, fraction = 3)
            BigDecimal quantity,

            @NotNull
            @PositiveOrZero
            @Digits(integer = 12, fraction = 2)
            BigDecimal discount

    ) {}

    public record Cart(

            @Positive
            Long customerId,

            @NotNull
            Mode mode,

            @NotEmpty
            @Size(max = 50)
            List<@NotNull @Valid Item> items

    ) {}

    public record Payment(

            @NotNull
            UUID requestId,

            @NotNull
            @Valid
            Cart cart,

            @NotNull
            @Pattern(regexp = "[a-f0-9]{64}")
            String quoteId

    ) {}

    public record ProductRow(

            long id,

            String name,

            String sku,

            String unit,

            BigDecimal price,

            BigDecimal stock

    ) {}

    public record Line(

            long productId,

            String name,

            String sku,

            String unit,

            BigDecimal price,

            BigDecimal quantity,

            BigDecimal discount,

            BigDecimal rate,

            BigDecimal gst,

            BigDecimal total

    ) {}

    public record Bill(

            String shop,

            String customer,

            Mode mode,

            List<Line> lines,

            BigDecimal gross,

            BigDecimal discount,

            BigDecimal gst,

            BigDecimal total

    ) {}

    public record Preview(

            String quoteId,

            Bill bill

    ) {}

    public record Receipt(

            long id,

            LocalDateTime createdAt,

            Bill bill

    ) {}
}