package com.electromart.customer.repository;

import com.electromart.customer.entity.Customer;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface CustomerRepository extends JpaRepository<Customer, Long> {

    Optional<Customer> findByIdAndShop_Id(Long id, Long shopId);

    boolean existsByShop_IdAndPhone(Long shopId, String phone);

    @Query("""
        select c from Customer c
         where c.shop.id = :shopId
           and (:active is null or c.active = :active)
           and (:term = ''
             or locate(lower(:term), lower(c.name)) > 0
             or locate(:term, c.phone) > 0
             or locate(lower(:term), lower(coalesce(c.businessName, ''))) > 0
             or locate(lower(:term), lower(coalesce(c.gstin, ''))) > 0)
        """)
    Page<Customer> search(@Param("shopId") Long shopId,
                          @Param("term") String term,
                          @Param("active") Boolean active,
                          Pageable pageable);
}
