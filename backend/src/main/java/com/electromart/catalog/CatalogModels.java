package com.electromart.catalog;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/** Explicit catalogue projections. No persistence object or cost data is serialized. */
public final class CatalogModels {
    private CatalogModels() { }

    public enum Kind {
        CATEGORY("categories", "categories", Set.of("id", "name")),
        BRAND("brands", "brands", Set.of("id", "name")),
        UNIT("units", "units", Set.of("id", "code")),
        TAX_RATE("tax_rates", "tax-rates", Set.of("id", "code"));

        final String table;
        final String path;
        final Set<String> sorts;
        Kind(String table, String path, Set<String> sorts) {
            this.table = table; this.path = path; this.sorts = sorts;
        }
        String permission(boolean write) { return path + (write ? ":write" : ":read"); }
    }

    public interface Versioned { String id(); String version(); }
    public record Page<T>(List<T> items, int page, int size, long totalElements) { }
    public record Category(String id, String name, boolean active, String version) implements Versioned { }
    public record Brand(String id, String name, boolean active, String version) implements Versioned { }
    public record Unit(String id, String code, String name, boolean fractional, boolean active,
                       String version) implements Versioned { }
    public record TaxRate(String id, String code, String rate, LocalDate effectiveFrom,
                          LocalDate effectiveTo, boolean active, String version) implements Versioned { }
    public record Product(String id, String sku, String name, String categoryId, String categoryName,
                          String brandId, String brandName, String baseUnitId, String baseUnitCode,
                          String baseUnitName, boolean fractional, String taxRateId, String taxRateCode,
                          String taxRate, String hsn, int warrantyMonths, boolean active,
                          String version) implements Versioned { }

    public record NameInput(String name) { }
    public record UnitInput(String code, String name, boolean fractional) { }
    public record TaxRateInput(String code, BigDecimal rate, LocalDate effectiveFrom, LocalDate effectiveTo) { }
    public record ProductInput(String sku, String name, long categoryId, Long brandId, long baseUnitId,
                               long taxRateId, String hsn, int warrantyMonths) { }
    public record Query(int page, int size, String search, Boolean active, String sort, boolean ascending) { }
}
