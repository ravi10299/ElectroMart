package com.electromart.supplier.repository;

import com.electromart.supplier.entity.Supplier;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface SupplierRepository
        extends JpaRepository<Supplier, Long> {

    Optional<Supplier> findByIdAndShop_Id(
            Long id,
            Long shopId
    );

    boolean existsByShop_IdAndSupplierCodeIgnoreCase(
            Long shopId,
            String supplierCode
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT s
            FROM Supplier s
            WHERE s.id = :id
            AND s.shop.id = :shopId
            """)
    Optional<Supplier> findForUpdate(
            @Param("id") Long id,
            @Param("shopId") Long shopId
    );

    @Query("""
            SELECT s
            FROM Supplier s
            WHERE s.shop.id = :shopId

            AND (
                :search = ''
                OR LOCATE(
                    LOWER(:search),
                    LOWER(s.companyName)
                ) > 0
                OR LOCATE(
                    LOWER(:search),
                    LOWER(s.supplierCode)
                ) > 0
                OR LOCATE(
                    LOWER(:search),
                    LOWER(COALESCE(s.contactPerson, ''))
                ) > 0
                OR LOCATE(
                    LOWER(:search),
                    LOWER(COALESCE(s.phone, ''))
                ) > 0
            )

            AND (
                :active IS NULL
                OR s.active = :active
            )
            """)
    Page<Supplier> searchSuppliers(

            @Param("shopId") Long shopId,

            @Param("search") String search,

            @Param("active") Boolean active,

            Pageable pageable

    );

}