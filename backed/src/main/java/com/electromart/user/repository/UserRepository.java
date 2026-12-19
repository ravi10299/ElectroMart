package com.electromart.user.repository;

import com.electromart.user.entity.AppUser;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface UserRepository
        extends JpaRepository<AppUser, Long> {

    Optional<AppUser> findByEmailIgnoreCase(
            String email
    );

    boolean existsByEmailIgnoreCase(
            String email
    );

    List<AppUser> findAllByShopId(
            Long shopId
    );

    Optional<AppUser> findByIdAndShop_Id(

            Long id,

            Long shopId

    );

    @Query("""
            SELECT u
            FROM AppUser u
            WHERE u.shop.id = :shopId
            AND (
                :search = ''
                OR LOCATE(
                    LOWER(:search),
                    LOWER(u.fullName)
                ) > 0
                OR LOCATE(
                    LOWER(:search),
                    LOWER(u.email)
                ) > 0
            )
            """)
    Page<AppUser> searchEmployees(

            @Param("shopId") Long shopId,

            @Param("search") String search,

            Pageable pageable

    );

}