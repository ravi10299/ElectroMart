package com.electromart.purchase.entity;

import com.electromart.common.entity.BaseEntity;
import com.electromart.product.entity.Product;
import com.electromart.product.enums.ProductUnit;
import com.electromart.shop.entity.Shop;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "purchase_items")
public class PurchaseItem extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shop_id", nullable = false)
    private Shop shop;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "purchase_id", nullable = false)
    private Purchase purchase;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(name = "product_name", nullable = false, length = 150)
    private String productName;

    @Column(nullable = false, length = 60)
    private String sku;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private ProductUnit unit;

    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal quantity;

    @Column(name = "unit_price", nullable = false,
            precision = 12, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "gross_amount", nullable = false,
            precision = 14, scale = 2)
    private BigDecimal grossAmount;

    @Column(name = "discount_amount", nullable = false,
            precision = 14, scale = 2)
    private BigDecimal discountAmount;

    @Column(name = "taxable_amount", nullable = false,
            precision = 14, scale = 2)
    private BigDecimal taxableAmount;

    @Column(name = "gst_rate", nullable = false,
            precision = 5, scale = 2)
    private BigDecimal gstRate;

    @Column(name = "tax_amount", nullable = false,
            precision = 14, scale = 2)
    private BigDecimal taxAmount;

    @Column(name = "line_total", nullable = false,
            precision = 14, scale = 2)
    private BigDecimal lineTotal;

}