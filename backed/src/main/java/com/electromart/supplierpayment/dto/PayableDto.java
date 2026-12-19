package com.electromart.supplierpayment.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

public final class PayableDto {
    private PayableDto() {}

    public record Source(String type, Long sourceId, long supplierId, String supplier,
                         String number, LocalDate date, BigDecimal total, BigDecimal paid) {}

    public record Open(@NotBlank String type, Long sourceId, @Positive long supplierId,
                       @NotBlank @Size(max=80) String number, @NotNull LocalDate date,
                       @NotNull @Positive @Digits(integer=12,fraction=2) BigDecimal total,
                       @NotNull @PositiveOrZero @Digits(integer=12,fraction=2) BigDecimal prior) {}

    public record Pay(@NotNull UUID requestId, @Positive long invoiceId,
                      @NotNull @Positive @Digits(integer=12,fraction=2) BigDecimal expectedDue,
                      @NotNull @Positive @Digits(integer=12,fraction=2) BigDecimal amount,
                      @NotNull @Pattern(regexp="CASH|UPI|BANK") String mode,
                      @NotNull @Size(max=80) String reference) {}

    public record Bill(long id, long supplierId, String supplier, String number,
                       LocalDate date, BigDecimal total, BigDecimal prior,
                       BigDecimal paid, BigDecimal due) {}

    public record Receipt(long id, long invoiceId, long actorId, BigDecimal amount,
                          String mode, String reference, BigDecimal balance, LocalDateTime time) {}

    public record Book(List<Source> sources, List<Bill> bills, List<Receipt> receipts) {}
}