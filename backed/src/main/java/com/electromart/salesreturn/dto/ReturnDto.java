package com.electromart.salesreturn.dto;

import com.electromart.billing.Pos;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public final class ReturnDto {

    private ReturnDto() {
    }

    public record Form(

            @NotNull
            UUID requestId,

            @NotNull
            @Positive
            Long productId,

            @NotNull
            @Positive
            @Digits(integer = 9, fraction = 3)
            BigDecimal quantity,

            @NotNull
            Boolean restock,

            @NotNull
            @Pattern(regexp = "CASH|UPI|CARD")
            String mode,

            @NotBlank
            @Size(max = 200)
            String reason

    ) {}

    public record Entry(

            long id,

            long saleId,

            long productId,

            long actorId,

            BigDecimal quantity,

            BigDecimal amount,

            BigDecimal gst,

            BigDecimal adjusted,

            BigDecimal refund,

            String mode,

            String reason,

            Long movementId,

            LocalDateTime createdAt

    ) {}

    public record Detail(

            Pos.Receipt receipt,

            List<Entry> history

    ) {}

    public record Quote(

            long revision,

            BigDecimal amount,

            BigDecimal gst,

            BigDecimal adjusted,

            BigDecimal refund

    ) {}
}