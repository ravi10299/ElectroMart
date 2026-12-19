package com.electromart.inventory.entity;

import com.electromart.common.entity.BaseEntity;
import com.electromart.product.entity.Product;
import com.electromart.purchase.entity.Purchase;
import com.electromart.shop.entity.Shop;
import com.electromart.user.entity.AppUser;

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
@Table(name = "stock_movements")
public class StockMovement extends BaseEntity {

    public enum MovementType {

        PURCHASE_IN,
        OPENING_STOCK,
        ADJUSTMENT_IN,
        ADJUSTMENT_OUT

    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shop_id", nullable = false)
    private Shop shop;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "purchase_id")
    private Purchase purchase;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by", nullable = false)
    private AppUser createdBy;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "movement_type", nullable = false, length = 30)
    private MovementType movementType;

    @Column(
            name = "quantity_change",
            nullable = false,
            precision = 15,
            scale = 3
    )
    private BigDecimal quantityChange;

    @Column(
            name = "balance_after",
            nullable = false,
            precision = 15,
            scale = 3
    )
    private BigDecimal balanceAfter;

    @Column(length = 250)
    private String reason;

    @Column(name = "request_id", length = 36)
    private String requestId;

}