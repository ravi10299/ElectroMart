package com.electromart.credit.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public final class CreditDto {

    private CreditDto() {
    }

    public record Account(

            long id,

            String name,

            String phone,

            BigDecimal creditLimit,

            BigDecimal due

    ) {}

    public record Bill(

            long saleId,

            LocalDateTime createdAt,

            BigDecimal total,

            BigDecimal paid,

            BigDecimal due

    ) {}

    public record Entry(

            long id,

            long saleId,

            BigDecimal amount,

            String mode,

            long collectedBy,

            LocalDateTime createdAt

    ) {}

    public record Ledger(

            Account account,

            List<Bill> bills,

            List<Entry> payments

    ) {}

    public record Payment(

            @NotNull
            UUID requestId,

            @NotNull
            @Positive
            Long saleId,

            @NotNull
            @Positive
            @Digits(integer = 12, fraction = 2)
            BigDecimal amount,

            @NotNull
            @Positive
            @Digits(integer = 12, fraction = 2)
            BigDecimal expectedDue,

            @NotNull
            @Pattern(regexp = "CASH|UPI|CARD")
            String mode

    ) {}
}