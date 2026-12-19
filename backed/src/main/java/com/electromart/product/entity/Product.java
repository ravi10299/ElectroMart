package com.electromart.product.entity;

import com.electromart.brand.entity.Brand;
import com.electromart.category.entity.Category;
import com.electromart.common.entity.BaseEntity;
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
@Table(
        name = "products",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_products_shop_sku",
                        columnNames = {"shop_id", "sku"}
                ),
                @UniqueConstraint(
                        name = "uk_products_shop_barcode",
                        columnNames = {"shop_id", "barcode"}
                )
        }
)
public class Product extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shop_id", nullable = false)
    private Shop shop;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "brand_id")
    private Brand brand;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(nullable = false, length = 60)
    private String sku;

    @Column(length = 64)
    private String barcode;

    @Column(name = "model_number", length = 100)
    private String modelNumber;

    @Column(length = 500)
    private String description;

    @Column(name = "hsn_code", length = 8)
    private String hsnCode;

    @Column(
            name = "gst_rate",
            nullable = false,
            precision = 5,
            scale = 2
    )
    private BigDecimal gstRate;

    @Column(
            name = "purchase_price",
            nullable = false,
            precision = 12,
            scale = 2
    )
    private BigDecimal purchasePrice;

    @Column(
            name = "retail_price",
            nullable = false,
            precision = 12,
            scale = 2
    )
    private BigDecimal retailPrice;

    @Column(
            name = "wholesale_price",
            nullable = false,
            precision = 12,
            scale = 2
    )
    private BigDecimal wholesalePrice;

    @Column(
            nullable = false,
            precision = 12,
            scale = 2
    )
    private BigDecimal mrp;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private ProductUnit unit;

    @Column(
            name = "low_stock_limit",
            nullable = false,
            precision = 12,
            scale = 3
    )
    private BigDecimal lowStockLimit = BigDecimal.ZERO;

    @Column(name = "warranty_months", nullable = false)
    private int warrantyMonths;

    @Column(nullable = false)
    private boolean active = true;

}