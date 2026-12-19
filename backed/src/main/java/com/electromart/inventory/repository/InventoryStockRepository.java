package com.electromart.inventory.repository;

import com.electromart.inventory.dto.InventoryRow;
import com.electromart.inventory.dto.InventorySummary;
import com.electromart.inventory.entity.InventoryStock;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface InventoryStockRepository
        extends JpaRepository<InventoryStock, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<InventoryStock> findByShop_IdAndProduct_Id(
            Long shopId,
            Long productId
    );

    String STOCK_FROM = """
            FROM Product p
            JOIN p.category c
            LEFT JOIN InventoryStock s
                ON s.product.id = p.id
                AND s.shop.id = p.shop.id
            WHERE p.shop.id = :shopId
            """;

    String STOCK_FILTER = """
            AND (
                :search = ''
                OR LOCATE(
                    LOWER(:search),
                    LOWER(p.name)
                ) > 0
                OR LOCATE(
                    LOWER(:search),
                    LOWER(p.sku)
                ) > 0
                OR LOCATE(
                    LOWER(:search),
                    LOWER(COALESCE(p.barcode, ''))
                ) > 0
            )
            AND (
                :categoryId IS NULL
                OR c.id = :categoryId
            )
            AND (
                :status = 'ALL'
                OR (
                    :status = 'OUT_OF_STOCK'
                    AND COALESCE(s.quantity, 0BD) = 0
                )
                OR (
                    :status = 'LOW_STOCK'
                    AND COALESCE(s.quantity, 0BD) > 0
                    AND COALESCE(s.quantity, 0BD)
                        <= p.lowStockLimit
                )
                OR (
                    :status = 'IN_STOCK'
                    AND COALESCE(s.quantity, 0BD)
                        > p.lowStockLimit
                )
            )
            """;

    @Query(
            value = """
                SELECT new com.electromart.inventory.dto.InventoryRow(
                    p.id,
                    p.name,
                    p.sku,
                    c.id,
                    c.name,
                    p.unit,
                    p.active,
                    COALESCE(s.quantity, 0BD),
                    p.lowStockLimit,
                    CASE
                        WHEN COALESCE(s.quantity, 0BD) = 0
                            THEN 'OUT_OF_STOCK'
                        WHEN COALESCE(s.quantity, 0BD)
                            <= p.lowStockLimit
                            THEN 'LOW_STOCK'
                        ELSE 'IN_STOCK'
                    END
                )
                """ + STOCK_FROM + STOCK_FILTER
                    + " ORDER BY p.name ASC, p.id ASC",

            countQuery =
                    "SELECT COUNT(p.id) "
                            + STOCK_FROM
                            + STOCK_FILTER
    )
    Page<InventoryRow> searchInventory(

            @Param("shopId") Long shopId,

            @Param("search") String search,

            @Param("categoryId") Long categoryId,

            @Param("status") String status,

            Pageable pageable

    );

    @Query("""
            SELECT new com.electromart.inventory.dto.InventorySummary(

                COUNT(p.id),

                COUNT(
                    CASE
                        WHEN COALESCE(s.quantity, 0BD)
                            > p.lowStockLimit
                        THEN 1 ELSE NULL
                    END
                ),

                COUNT(
                    CASE
                        WHEN COALESCE(s.quantity, 0BD) > 0
                        AND COALESCE(s.quantity, 0BD)
                            <= p.lowStockLimit
                        THEN 1 ELSE NULL
                    END
                ),

                COUNT(
                    CASE
                        WHEN COALESCE(s.quantity, 0BD) = 0
                        THEN 1 ELSE NULL
                    END
                )
            )
            """ + STOCK_FROM + " AND p.active = true")
    InventorySummary getSummary(
            @Param("shopId") Long shopId
    );

}