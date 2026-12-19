package com.electromart.report.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class ReportDto {

    private ReportDto() {
    }

    public record Sheet(

            String title,

            List<String> columns,

            List<List<Object>> rows

    ) {}

    public record Cost(

            BigDecimal amount,

            long fallback

    ) {}

    public record Result(

            LocalDate from,

            LocalDate to,

            BigDecimal sales,

            BigDecimal returns,

            BigDecimal net,

            BigDecimal expenses,

            BigDecimal profit,

            BigDecimal outstanding,

            String costNote,

            List<Sheet> sheets

    ) {}
}