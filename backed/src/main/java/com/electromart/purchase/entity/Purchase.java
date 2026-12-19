package com.electromart.purchase.entity;

import com.electromart.common.entity.BaseEntity;
import com.electromart.shop.entity.Shop;
import com.electromart.supplier.entity.Supplier;
import com.electromart.user.entity.AppUser;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "purchases")
public class Purchase extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shop_id", nullable = false)
    private Shop shop;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "supplier_id", nullable = false)
    private Supplier supplier;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by", nullable = false)
    private AppUser createdBy;

    @Column(name = "supplier_name", nullable = false, length = 150)
    private String supplierName;

    @Column(name = "supplier_code", nullable = false, length = 30)
    private String supplierCode;

    @Column(name = "invoice_number", nullable = false, length = 80)
    private String invoiceNumber;

    @Column(name = "purchase_date", nullable = false)
    private LocalDate purchaseDate;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal subtotal;

    @Column(name = "discount_amount", nullable = false,
            precision = 14, scale = 2)
    private BigDecimal discountAmount;

    @Column(name = "tax_amount", nullable = false,
            precision = 14, scale = 2)
    private BigDecimal taxAmount;

    @Column(name = "grand_total", nullable = false,
            precision = 14, scale = 2)
    private BigDecimal grandTotal;

    @Column(name = "paid_amount", nullable = false,
            precision = 14, scale = 2)
    private BigDecimal paidAmount;

    @Column(length = 500)
    private String notes;

    @OneToMany(
            mappedBy = "purchase",
            cascade = CascadeType.PERSIST,
            fetch = FetchType.LAZY
    )
    @OrderBy("id ASC")
    private List<PurchaseItem> items = new ArrayList<>();

    public void addItem(PurchaseItem item) {

        items.add(item);

        item.setPurchase(this);

        item.setShop(this.shop);
    }

}