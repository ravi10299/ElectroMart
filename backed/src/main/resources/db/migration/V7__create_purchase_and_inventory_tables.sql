ALTER TABLE products
    ADD CONSTRAINT uk_products_shop_id
        UNIQUE (shop_id, id);

ALTER TABLE users
    ADD CONSTRAINT uk_users_shop_id
        UNIQUE (shop_id, id);


CREATE TABLE purchases (

                           id BIGINT NOT NULL AUTO_INCREMENT,

                           shop_id BIGINT NOT NULL,

                           supplier_id BIGINT NOT NULL,

                           created_by BIGINT NOT NULL,

                           supplier_name VARCHAR(150) NOT NULL,

                           supplier_code VARCHAR(30) NOT NULL,

                           invoice_number VARCHAR(80) NOT NULL,

                           purchase_date DATE NOT NULL,

                           subtotal DECIMAL(14, 2) NOT NULL,

                           discount_amount DECIMAL(14, 2) NOT NULL,

                           tax_amount DECIMAL(14, 2) NOT NULL,

                           grand_total DECIMAL(14, 2) NOT NULL,

                           paid_amount DECIMAL(14, 2) NOT NULL,

                           notes VARCHAR(500),

                           created_at DATETIME(6) NOT NULL
        DEFAULT CURRENT_TIMESTAMP(6),

                           updated_at DATETIME(6) NOT NULL
        DEFAULT CURRENT_TIMESTAMP(6)
        ON UPDATE CURRENT_TIMESTAMP(6),

                           CONSTRAINT pk_purchases
                               PRIMARY KEY (id),

                           CONSTRAINT fk_purchases_shop
                               FOREIGN KEY (shop_id)
                                   REFERENCES shops(id),

                           CONSTRAINT fk_purchases_supplier
                               FOREIGN KEY (shop_id, supplier_id)
                                   REFERENCES suppliers(shop_id, id),

                           CONSTRAINT fk_purchases_user
                               FOREIGN KEY (shop_id, created_by)
                                   REFERENCES users(shop_id, id),

                           CONSTRAINT uk_purchases_shop_id
                               UNIQUE (shop_id, id),

                           CONSTRAINT uk_purchases_invoice
                               UNIQUE (shop_id, supplier_id, invoice_number),

                           CONSTRAINT chk_purchases_amounts
                               CHECK (
                                   subtotal >= 0
                                       AND discount_amount >= 0
                                       AND discount_amount <= subtotal
                                       AND tax_amount >= 0
                                       AND grand_total > 0
                                       AND grand_total =
                                           subtotal - discount_amount + tax_amount
                                       AND paid_amount >= 0
                                       AND paid_amount <= grand_total
                                   ),

                           INDEX idx_purchases_shop_date
                               (shop_id, purchase_date, id)

) ENGINE=InnoDB
DEFAULT CHARSET=utf8mb4
COLLATE=utf8mb4_0900_ai_ci;


CREATE TABLE purchase_items (

                                id BIGINT NOT NULL AUTO_INCREMENT,

                                shop_id BIGINT NOT NULL,

                                purchase_id BIGINT NOT NULL,

                                product_id BIGINT NOT NULL,

                                product_name VARCHAR(150) NOT NULL,

                                sku VARCHAR(60) NOT NULL,

                                unit VARCHAR(20) NOT NULL,

                                quantity DECIMAL(12, 3) NOT NULL,

                                unit_price DECIMAL(12, 2) NOT NULL,

                                gross_amount DECIMAL(14, 2) NOT NULL,

                                discount_amount DECIMAL(14, 2) NOT NULL,

                                taxable_amount DECIMAL(14, 2) NOT NULL,

                                gst_rate DECIMAL(5, 2) NOT NULL,

                                tax_amount DECIMAL(14, 2) NOT NULL,

                                line_total DECIMAL(14, 2) NOT NULL,

                                created_at DATETIME(6) NOT NULL
        DEFAULT CURRENT_TIMESTAMP(6),

                                updated_at DATETIME(6) NOT NULL
        DEFAULT CURRENT_TIMESTAMP(6)
        ON UPDATE CURRENT_TIMESTAMP(6),

                                CONSTRAINT pk_purchase_items
                                    PRIMARY KEY (id),

                                CONSTRAINT fk_purchase_items_purchase
                                    FOREIGN KEY (shop_id, purchase_id)
                                        REFERENCES purchases(shop_id, id),

                                CONSTRAINT fk_purchase_items_product
                                    FOREIGN KEY (shop_id, product_id)
                                        REFERENCES products(shop_id, id),

                                CONSTRAINT uk_purchase_items_product
                                    UNIQUE (purchase_id, product_id),

                                CONSTRAINT chk_purchase_items_amounts
                                    CHECK (
                                        quantity > 0
                                            AND unit_price >= 0
                                            AND gross_amount >= 0
                                            AND discount_amount >= 0
                                            AND discount_amount <= gross_amount
                                            AND taxable_amount =
                                                gross_amount - discount_amount
                                            AND gst_rate BETWEEN 0 AND 100
                                            AND tax_amount >= 0
                                            AND line_total = taxable_amount + tax_amount
                                        )

) ENGINE=InnoDB
DEFAULT CHARSET=utf8mb4
COLLATE=utf8mb4_0900_ai_ci;


CREATE TABLE inventory_stock (

                                 id BIGINT NOT NULL AUTO_INCREMENT,

                                 shop_id BIGINT NOT NULL,

                                 product_id BIGINT NOT NULL,

                                 quantity DECIMAL(15, 3) NOT NULL DEFAULT 0,

                                 created_at DATETIME(6) NOT NULL
        DEFAULT CURRENT_TIMESTAMP(6),

                                 updated_at DATETIME(6) NOT NULL
        DEFAULT CURRENT_TIMESTAMP(6)
        ON UPDATE CURRENT_TIMESTAMP(6),

                                 CONSTRAINT pk_inventory_stock
                                     PRIMARY KEY (id),

                                 CONSTRAINT fk_inventory_stock_product
                                     FOREIGN KEY (shop_id, product_id)
                                         REFERENCES products(shop_id, id),

                                 CONSTRAINT uk_inventory_stock_product
                                     UNIQUE (shop_id, product_id),

                                 CONSTRAINT chk_inventory_stock_quantity
                                     CHECK (quantity >= 0)

) ENGINE=InnoDB
DEFAULT CHARSET=utf8mb4
COLLATE=utf8mb4_0900_ai_ci;


CREATE TABLE stock_movements (

                                 id BIGINT NOT NULL AUTO_INCREMENT,

                                 shop_id BIGINT NOT NULL,

                                 product_id BIGINT NOT NULL,

                                 purchase_id BIGINT,

                                 created_by BIGINT NOT NULL,

                                 movement_type VARCHAR(30) NOT NULL,

                                 quantity_change DECIMAL(15, 3) NOT NULL,

                                 balance_after DECIMAL(15, 3) NOT NULL,

                                 created_at DATETIME(6) NOT NULL
        DEFAULT CURRENT_TIMESTAMP(6),

                                 updated_at DATETIME(6) NOT NULL
        DEFAULT CURRENT_TIMESTAMP(6)
        ON UPDATE CURRENT_TIMESTAMP(6),

                                 CONSTRAINT pk_stock_movements
                                     PRIMARY KEY (id),

                                 CONSTRAINT fk_stock_movements_product
                                     FOREIGN KEY (shop_id, product_id)
                                         REFERENCES products(shop_id, id),

                                 CONSTRAINT fk_stock_movements_purchase
                                     FOREIGN KEY (shop_id, purchase_id)
                                         REFERENCES purchases(shop_id, id),

                                 CONSTRAINT fk_stock_movements_user
                                     FOREIGN KEY (shop_id, created_by)
                                         REFERENCES users(shop_id, id),

                                 CONSTRAINT uk_stock_movements_purchase
                                     UNIQUE (shop_id, purchase_id, product_id),

                                 CONSTRAINT chk_stock_movements_quantity
                                     CHECK (
                                         quantity_change <> 0
                                             AND balance_after >= 0
                                         ),

                                 CONSTRAINT chk_stock_movements_purchase_in
                                     CHECK (
                                         movement_type <> 'PURCHASE_IN'
                                             OR (
                                             purchase_id IS NOT NULL
                                                 AND quantity_change > 0
                                             )
                                         ),

                                 INDEX idx_stock_movements_history
                                     (shop_id, product_id, id)

) ENGINE=InnoDB
DEFAULT CHARSET=utf8mb4
COLLATE=utf8mb4_0900_ai_ci;