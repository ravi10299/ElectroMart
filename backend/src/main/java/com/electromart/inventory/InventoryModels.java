package com.electromart.inventory;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class InventoryModels {
    private InventoryModels() { }
    public record Query(int page, int size, String search) { }
    public record Page<T>(List<T> items, int page, int size, long totalElements) { }
    public record CountInput(long productId, BigDecimal countedQuantity, String reason) { }
    public record Balance(String productId, String sku, String name, String unitCode, boolean fractional,
                          boolean active, boolean recorded, boolean counted, String quantity, String version) { }
    public record Movement(String id, String productId, String adjustmentId, String receiptLineId, String sourceType, String delta, String balanceAfter,
                           Instant occurredAt, String reason) { }
    public record CountResult(String adjustmentId, String productId, String beforeQuantity, String afterQuantity,
                              String delta, String balanceVersion, Instant postedAt, boolean replayed) { }
}
