package com.electromart.product.repository;

import com.electromart.product.entity.Product;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface ProductRepository
        extends JpaRepository<Product, Long> {

    @EntityGraph(attributePaths = {"category", "brand"})
    Optional<Product> findByIdAndShop_Id(
            Long id,
            Long shopId
    );

    boolean existsByShop_IdAndSkuIgnoreCase(
            Long shopId,
            String sku
    );

    boolean existsByShop_IdAndSkuIgnoreCaseAndIdNot(
            Long shopId,
            String sku,
            Long id
    );

    boolean existsByShop_IdAndBarcodeIgnoreCase(
            Long shopId,
            String barcode
    );

    boolean existsByShop_IdAndBarcodeIgnoreCaseAndIdNot(
            Long shopId,
            String barcode,
            Long id
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT p
            FROM Product p
            WHERE p.id = :id
            AND p.shop.id = :shopId
            """)
    Optional<Product> findForUpdate(
            @Param("id") Long id,
            @Param("shopId") Long shopId
    );

    @EntityGraph(attributePaths = {"category", "brand"})
    @Query("""
            SELECT p
            FROM Product p
            JOIN p.category c
            LEFT JOIN p.brand b
            WHERE p.shop.id = :shopId

            AND (
                :search = ''
                OR LOCATE(LOWER(:search), LOWER(p.name)) > 0
                OR LOCATE(LOWER(:search), LOWER(p.sku)) > 0
                OR LOCATE(
                    LOWER(:search),
                    LOWER(COALESCE(p.barcode, ''))
                ) > 0
            )

            AND (:categoryId IS NULL OR c.id = :categoryId)
            AND (:brandId IS NULL OR b.id = :brandId)
            AND (:active IS NULL OR p.active = :active)
            """)
    Page<Product> searchProducts(

            @Param("shopId") Long shopId,

            @Param("search") String search,

            @Param("categoryId") Long categoryId,

            @Param("brandId") Long brandId,

            @Param("active") Boolean active,

            Pageable pageable

    );

}