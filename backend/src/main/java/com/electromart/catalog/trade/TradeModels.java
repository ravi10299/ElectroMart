package com.electromart.catalog.trade;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import com.electromart.catalog.CatalogModels.Product;

/** Selling configuration only. Monetary values and database identifiers never cross JSON as numbers. */
public final class TradeModels {
    private TradeModels() { }

    public interface Versioned { String version(); }
    public enum TaxBasis { INCLUSIVE, EXCLUSIVE }
    public enum BarcodeMode { MANUAL, GENERATE }

    public record PriceInput(BigDecimal retailPrice, BigDecimal wholesalePrice, TaxBasis taxBasis, String reason) { }
    public record BarcodeInput(BarcodeMode mode, String barcode) { }
    public record DeactivateInput(String reason) { }
    public record Query(int page, int size, Boolean active) { }

    public record SellingDetails(Product product, String productUnitId, String version,
                                 String currency, PriceSnapshot currentPrice) implements Versioned { }
    public record PriceSnapshot(String id, String productVersion, String retailPrice, String wholesalePrice,
                                TaxBasis taxBasis, Instant changedAt) { }
    public record PriceRevision(String id, String productVersion, String retailPrice, String wholesalePrice,
                                TaxBasis taxBasis, Instant changedAt, String reason,
                                String changedBy, String changedByName) { }
    public record BarcodeRecord(String id, String barcode, boolean generated, boolean active,
                                Instant createdAt, Instant deactivatedAt) { }
    public record BarcodeMutation(String version, BarcodeRecord barcode) implements Versioned { }
    public record BarcodeLookup(BarcodeRecord barcode, SellingDetails sellingDetails) { }
    public record TradePage<T>(List<T> items, int page, int size, long totalElements,
                               String version) implements Versioned {
        public TradePage { items = List.copyOf(items); }
    }
}
