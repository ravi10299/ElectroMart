package com.electromart.dashboard.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record DashboardDto(
        LocalDateTime asOf,
        BigDecimal todaySales,
        BigDecimal monthRevenue,
        BigDecimal todayProfit,
        long fallbackLines,
        Counts counts,
        List<Point> trend,
        List<Mode> modes,
        List<Bill> recent,
        List<Leader> top,
        List<Alert> low
) {

    public record Counts(
            long products,
            long customers,
            Long suppliers,
            BigDecimal due,
            long openBills
    ) {}

    public record Point(
            String month,
            BigDecimal sales,
            BigDecimal expenses
    ) {}

    public record Mode(
            String name,
            BigDecimal amount
    ) {}

    public record Bill(
            long id,
            LocalDateTime time,
            String mode,
            BigDecimal amount
    ) {}

    public record Leader(
            String name,
            String unit,
            BigDecimal qty,
            BigDecimal amount
    ) {}

    public record Alert(
            String name,
            String unit,
            BigDecimal qty,
            long total
    ) {}
}