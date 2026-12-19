package com.electromart.inventory.dto;

public record InventorySummary(

        Long activeProducts,

        Long inStock,

        Long lowStock,

        Long outOfStock

) {
}