package com.electromart.expense.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class ExpenseDto {

    private ExpenseDto() {
    }

    public record Form(

            @NotNull
            UUID requestId,

            @NotNull
            LocalDate spentOn,

            @NotNull
            @Pattern(
                    regexp = "RENT|SALARY|ELECTRICITY|TRANSPORT|REPAIR|OTHER"
            )
            String category,

            @NotNull
            @Positive
            @Digits(integer = 12, fraction = 2)
            BigDecimal amount,

            @NotNull
            @Pattern(regexp = "CASH|UPI|CARD")
            String mode,

            @NotBlank
            @Size(max = 200)
            String note

    ) {}

    public record Cancel(

            @NotBlank
            @Size(max = 200)
            String reason

    ) {}

    public record Row(

            long id,

            long actorId,

            LocalDate spentOn,

            String category,

            BigDecimal amount,

            String mode,

            String note,

            String voidReason

    ) {}

    public record Report(

            List<Row> rows,

            BigDecimal total

    ) {}
}