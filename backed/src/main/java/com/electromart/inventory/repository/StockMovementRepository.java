package com.electromart.inventory.repository;

import com.electromart.inventory.entity.StockMovement;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface StockMovementRepository
        extends JpaRepository<StockMovement, Long> {

    @EntityGraph(attributePaths = {
            "createdBy",
            "purchase"
    })
    Page<StockMovement> findAllByShop_IdAndProduct_Id(

            Long shopId,

            Long productId,

            Pageable pageable

    );

    boolean existsByShop_IdAndProduct_Id(

            Long shopId,

            Long productId

    );

    Optional<StockMovement> findByShop_IdAndRequestId(

            Long shopId,

            String requestId

    );

}