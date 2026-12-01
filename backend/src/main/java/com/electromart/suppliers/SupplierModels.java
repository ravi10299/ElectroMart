package com.electromart.suppliers;

import java.util.List;

/** All database IDs and versions cross the JSON boundary as decimal strings. */
public final class SupplierModels {
    private SupplierModels() { }
    public record Input(String name, String phone, String gstin, String address) { }
    public record Supplier(String id, String name, String phone, String gstin, String address,
                           boolean active, String version) { }
    public record Query(int page, int size, String search, Boolean active) { }
    public record Page(List<Supplier> items, int page, int size, long totalElements) { }
}
