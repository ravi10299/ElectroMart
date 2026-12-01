package com.electromart.supplier;

import java.util.List;

/** Safe supplier projections for Admin/Manager; no payable or unverified tax claims. */
public final class SupplierModels {
    private SupplierModels() { }
    public record Supplier(String id, String name, String phone, String gstin, String address,
                           boolean active, String version) { }
    public record SupplierInput(String name, String phone, String gstin, String address) { }
    public record Query(int page, int size, String search, Boolean active) { }
    public record Page<T>(List<T> items, int page, int size, long totalElements) { }
}
