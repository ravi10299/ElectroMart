package com.electromart.category.repository;

import com.electromart.category.entity.Category;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CategoryRepository
        extends JpaRepository<Category, Long> {

    Page<Category> findAllByShop_IdAndNameContainingIgnoreCase(
            Long shopId,
            String name,
            Pageable pageable
    );

    Optional<Category> findByIdAndShop_Id(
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

    List<Category> findAllByShop_IdOrderByNameAsc(
            Long shopId
    );

}