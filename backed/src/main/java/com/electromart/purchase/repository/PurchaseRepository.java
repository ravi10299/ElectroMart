package com.electromart.purchase.repository;

import com.electromart.purchase.entity.Purchase;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface PurchaseRepository
        extends JpaRepository<Purchase, Long> {

    Optional<Purchase> findByIdAndShop_Id(
            Long id,
            Long shopId
    );

    boolean existsByShop_IdAndSupplier_IdAndInvoiceNumberIgnoreCase(
            Long shopId,
            Long supplierId,
            String invoiceNumber
    );

    @Query("""
            SELECT p
            FROM Purchase p
            WHERE p.shop.id = :shopId

            AND (
                :search = ''
                OR LOCATE(
                    LOWER(:search),
                    LOWER(p.invoiceNumber)
                ) > 0
                OR LOCATE(
                    LOWER(:search),
                    LOWER(p.supplierName)
                ) > 0
                OR LOCATE(
                    LOWER(:search),
                    LOWER(p.supplierCode)
                ) > 0
            )
            """)
    Page<Purchase> searchPurchases(

            @Param("shopId") Long shopId,

            @Param("search") String search,

            Pageable pageable

    );

}