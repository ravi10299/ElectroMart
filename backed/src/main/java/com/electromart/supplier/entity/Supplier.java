package com.electromart.supplier.entity;

import com.electromart.common.entity.BaseEntity;
import com.electromart.shop.entity.Shop;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(
        name = "suppliers",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_suppliers_shop_code",
                        columnNames = {"shop_id", "supplier_code"}
                ),
                @UniqueConstraint(
                        name = "uk_suppliers_shop_id",
                        columnNames = {"shop_id", "id"}
                )
        }
)
public class Supplier extends BaseEntity {

    @ManyToOne(
            fetch = FetchType.LAZY,
            optional = false
    )
    @JoinColumn(name = "shop_id", nullable = false)
    private Shop shop;

    @Column(
            name = "supplier_code",
            nullable = false,
            length = 30
    )
    private String supplierCode;

    @Column(
            name = "company_name",
            nullable = false,
            length = 150
    )
    private String companyName;

    @Column(name = "contact_person", length = 100)
    private String contactPerson;

    @Column(length = 20)
    private String phone;

    @Column(length = 150)
    private String email;

    @Column(length = 15)
    private String gstin;

    @Column(length = 10)
    private String pan;

    @Column(length = 255)
    private String address;

    @Column(length = 100)
    private String city;

    @Column(length = 100)
    private String state;

    @Column(name = "pin_code", length = 6)
    private String pinCode;

    @Column(
            name = "opening_balance",
            nullable = false,
            precision = 12,
            scale = 2
    )
    private BigDecimal openingBalance = BigDecimal.ZERO;

    @Column(
            name = "credit_limit",
            precision = 12,
            scale = 2
    )
    private BigDecimal creditLimit;

    @Column(
            name = "payment_terms_days",
            nullable = false
    )
    private int paymentTermsDays;

    @Column(nullable = false)
    private boolean active = true;

}