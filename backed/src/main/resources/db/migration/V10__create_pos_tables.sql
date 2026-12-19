CREATE TABLE sales (
                       id BIGINT PRIMARY KEY AUTO_INCREMENT,

                       shop_id BIGINT NOT NULL,

                       created_by BIGINT NOT NULL,

                       customer_id BIGINT NULL,

                       request_id CHAR(36) NOT NULL,

                       request_hash CHAR(64) NOT NULL,

                       payment_mode VARCHAR(10) NOT NULL,

                       grand_total DECIMAL(24,2) NOT NULL,

                       gst_amount DECIMAL(24,2) NOT NULL,

                       bill_json JSON NOT NULL,

                       created_at DATETIME(6) NOT NULL
        DEFAULT CURRENT_TIMESTAMP(6),

                       UNIQUE KEY uk_sales_request (
                           shop_id,
                           request_id
                           ),

                       UNIQUE KEY uk_sales_shop (
                           shop_id,
                           id
                           ),

                       FOREIGN KEY (
                                    shop_id,
                                    created_by
                           )
                           REFERENCES users(shop_id, id),

                       FOREIGN KEY (
                                    shop_id,
                                    customer_id
                           )
                           REFERENCES customers(shop_id, id),

                       CHECK (
                           grand_total > 0
                               AND gst_amount >= 0
                           )

) ENGINE=InnoDB;


CREATE TABLE sale_items (

                            shop_id BIGINT NOT NULL,

                            sale_id BIGINT NOT NULL,

                            product_id BIGINT NOT NULL,

                            movement_id BIGINT NOT NULL UNIQUE,

                            quantity DECIMAL(12,3) NOT NULL,

                            unit_price DECIMAL(12,2) NOT NULL,

                            discount DECIMAL(22,2) NOT NULL,

                            gst_rate DECIMAL(5,2) NOT NULL,

                            gst_amount DECIMAL(22,2) NOT NULL,

                            line_total DECIMAL(22,2) NOT NULL,

                            PRIMARY KEY (
                                         sale_id,
                                         product_id
                                ),

                            FOREIGN KEY (
                                         shop_id,
                                         sale_id
                                )
                                REFERENCES sales(shop_id, id),

                            FOREIGN KEY (
                                         shop_id,
                                         product_id
                                )
                                REFERENCES products(shop_id, id),

                            FOREIGN KEY (
                                         movement_id
                                )
                                REFERENCES stock_movements(id),

                            CHECK (
                                quantity > 0
                                    AND discount >= 0
                                    AND line_total > 0
                                )

) ENGINE=InnoDB;