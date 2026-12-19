package com.electromart.shop.entity;

import com.electromart.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "shops")
public class Shop extends BaseEntity {

    @Column(
            name = "shop_code",
            nullable = false,
            unique = true,
            length = 30
    )
    private String shopCode;

    @Column(
            name = "shop_name",
            nullable = false,
            length = 150
    )
    private String shopName;

    @Column(name = "owner_name", length = 100)
    private String ownerName;

    @Column(name = "email", length = 150)
    private String email;

    @Column(name = "phone", length = 20)
    private String phone;

    @Column(name = "gstin", length = 15)
    private String gstin;

    @Column(name = "address", length = 255)
    private String address;

    @Column(name = "city", length = 100)
    private String city;

    @Column(name = "state", length = 100)
    private String state;

    @Column(name = "pin_code", length = 10)
    private String pinCode;

    @Column(name = "active", nullable = false)
    private boolean active = true;
}