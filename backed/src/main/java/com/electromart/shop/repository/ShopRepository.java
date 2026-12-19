package com.electromart.shop.repository;

import com.electromart.shop.entity.Shop;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ShopRepository
        extends JpaRepository<Shop, Long> {

    Optional<Shop> findByShopCode(String shopCode);

    boolean existsByShopCode(String shopCode);
}