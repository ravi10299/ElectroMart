CREATE TABLE customers (
                           id BIGINT NOT NULL AUTO_INCREMENT,
                           shop_id BIGINT NOT NULL,
                           name VARCHAR(120) NOT NULL,
                           phone VARCHAR(10) NOT NULL,
                           email VARCHAR(150) NULL,
                           business_name VARCHAR(120) NULL,
                           gstin VARCHAR(15) NULL,
                           address VARCHAR(300) NULL,
                           credit_limit DECIMAL(14,2) NOT NULL DEFAULT 0.00,
                           active BOOLEAN NOT NULL DEFAULT TRUE,
                           version BIGINT NOT NULL DEFAULT 0,
                           created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
                           updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
        ON UPDATE CURRENT_TIMESTAMP(6),

                           PRIMARY KEY (id),
                           CONSTRAINT uk_customers_shop_phone UNIQUE (shop_id, phone),
                           CONSTRAINT uk_customers_shop_id UNIQUE (shop_id, id),
                           CONSTRAINT fk_customers_shop FOREIGN KEY (shop_id) REFERENCES shops(id),
                           CONSTRAINT ck_customers_credit CHECK (credit_limit >= 0),
                           INDEX ix_customers_shop_active_id (shop_id, active, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
