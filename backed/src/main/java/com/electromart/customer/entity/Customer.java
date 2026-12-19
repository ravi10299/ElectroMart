package com.electromart.customer.entity;

import com.electromart.common.entity.BaseEntity;
import com.electromart.customer.dto.CustomerRequest;
import com.electromart.shop.entity.Shop;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;

@Entity
@Table(name = "customers")
public class Customer extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shop_id", nullable = false, updatable = false)
    private Shop shop;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false, length = 10)
    private String phone;

    @Column(length = 150)
    private String email;

    @Column(name = "business_name", length = 120)
    private String businessName;

    @Column(length = 15)
    private String gstin;

    @Column(length = 300)
    private String address;

    @Column(name = "credit_limit", nullable = false, precision = 14, scale = 2)
    private BigDecimal creditLimit;

    @Column(nullable = false)
    private boolean active = true;

    @Version
    @Column(nullable = false)
    private long version;

    protected Customer() {}

    public Customer(Shop shop, CustomerRequest request) {
        this.shop = shop;
        updateDetails(request);
    }

    public void updateDetails(CustomerRequest request) {
        name = request.name();
        phone = request.phone();
        email = request.email();
        businessName = request.businessName();
        gstin = request.gstin();
        address = request.address();
        creditLimit = request.creditLimit();
    }

    public void setActive(boolean active) { this.active = active; }
    public String getName() { return name; }
    public String getPhone() { return phone; }
    public String getEmail() { return email; }
    public String getBusinessName() { return businessName; }
    public String getGstin() { return gstin; }
    public String getAddress() { return address; }
    public BigDecimal getCreditLimit() { return creditLimit; }
    public boolean isActive() { return active; }
    public long getVersion() { return version; }
}
