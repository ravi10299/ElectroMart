package com.electromart.purchase;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Goods received into stock, without invoices, tax posting, payables or payments. */
public final class PurchaseModels {
    private PurchaseModels() { }
    public record LineInput(long productId, BigDecimal quantity, BigDecimal unitCost) { }
    public record ReceiptInput(long supplierId, String documentReference, LocalDate documentDate,
                               List<LineInput> items) {
        public ReceiptInput { items=List.copyOf(items); }
    }
    public record Line(String id,String productId,String sku,String productName,String unitCode,
                       String quantity,String unitCost,String lineTotal) { }
    public record Summary(String id,String supplierId,String supplierName,String documentReference,
                          LocalDate documentDate,String totalCost,int lineCount,Instant postedAt) { }
    public record Receipt(Summary summary,List<Line> items,boolean replayed) {
        public Receipt { items=List.copyOf(items); }
    }
    public record Query(int page,int size,String search) { }
    public record Page<T>(List<T> items,int page,int size,long totalElements) { }
}
