-- First inventory slice: authenticated physical counts in one product's existing base unit.
-- No purchase/sale posting, cost valuation or made-up opening balances.
-- Applied V1-V4 migrations remain immutable. All business rows are shop scoped.
SET time_zone = '+00:00';

CREATE TABLE stock_balances (
    id BIGINT NOT NULL AUTO_INCREMENT,
    shop_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    quantity DECIMAL(19,6) NOT NULL DEFAULT 0,
    version BIGINT NOT NULL DEFAULT 0,
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_by BIGINT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_stock_balances_shop_product (shop_id,product_id),
    KEY ix_stock_balances_product (product_id),
    KEY ix_stock_balances_updated_by (updated_by),
    CONSTRAINT fk_stock_balances_shop FOREIGN KEY (shop_id) REFERENCES shops (id),
    CONSTRAINT fk_stock_balances_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT fk_stock_balances_actor FOREIGN KEY (updated_by) REFERENCES users (id),
    CONSTRAINT ck_stock_balances_quantity CHECK (quantity >= 0),
    CONSTRAINT ck_stock_balances_version CHECK (version >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE stock_adjustments (
    id BIGINT NOT NULL AUTO_INCREMENT,
    shop_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    actor_id BIGINT NOT NULL,
    request_key CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    request_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    expected_version BIGINT NOT NULL,
    balance_version BIGINT NOT NULL,
    counted_quantity DECIMAL(19,6) NOT NULL,
    previous_quantity DECIMAL(19,6) NOT NULL,
    quantity_delta DECIMAL(19,6) NOT NULL,
    reason VARCHAR(255) NOT NULL,
    posted_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_stock_adjustments_request (shop_id,actor_id,request_key),
    KEY ix_stock_adjustments_product_time (shop_id,product_id,id),
    KEY ix_stock_adjustments_actor (actor_id),
    CONSTRAINT fk_stock_adjustments_shop FOREIGN KEY (shop_id) REFERENCES shops (id),
    CONSTRAINT fk_stock_adjustments_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT fk_stock_adjustments_actor FOREIGN KEY (actor_id) REFERENCES users (id),
    CONSTRAINT ck_stock_adjustments_values CHECK (
        expected_version >= 0 AND balance_version = expected_version + 1
        AND counted_quantity >= 0 AND previous_quantity >= 0
        AND quantity_delta = counted_quantity - previous_quantity
        AND CHAR_LENGTH(TRIM(reason)) BETWEEN 1 AND 255)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE stock_movements (
    id BIGINT NOT NULL AUTO_INCREMENT,
    shop_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    adjustment_id BIGINT NOT NULL,
    quantity_delta DECIMAL(19,6) NOT NULL,
    balance_after DECIMAL(19,6) NOT NULL,
    occurred_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_stock_movements_adjustment (adjustment_id),
    KEY ix_stock_movements_product_history (shop_id,product_id,id),
    CONSTRAINT fk_stock_movements_shop FOREIGN KEY (shop_id) REFERENCES shops (id),
    CONSTRAINT fk_stock_movements_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT fk_stock_movements_adjustment FOREIGN KEY (adjustment_id) REFERENCES stock_adjustments (id),
    CONSTRAINT ck_stock_movements_values CHECK (quantity_delta <> 0 AND balance_after >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- No rows are seeded. The first physical count creates a zero-to-count adjustment.
-- A zero-delta physical count is preserved in stock_adjustments/audit but produces no movement.
-- Runtime has SELECT over schema and UPDATE on the already protected catalogue fence.
-- New runtime grants are narrow: balances INSERT/UPDATE; adjustments/movements INSERT only.
