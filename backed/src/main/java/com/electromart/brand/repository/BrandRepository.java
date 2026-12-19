package com.electromart.brand.repository;

import com.electromart.brand.entity.Brand;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BrandRepository
        extends JpaRepository<Brand, Long> {

    Page<Brand> findAllByShop_IdAndNameContainingIgnoreCase(
            Long shopId,
            String name,
            Pageable pageable
    );

    Optional<Brand> findByIdAndShop_Id(
            Long id,
            Long shopId
    );

    boolean existsByShop_IdAndNameIgnoreCase(
            Long shopId,
            String name
    );

    boolean existsByShop_IdAndNameIgnoreCaseAndIdNot(
            Long shopId,
            String name,
            Long id
    );

    List<Brand> findAllByShop_IdOrderByNameAsc(
            Long shopId
    );

}