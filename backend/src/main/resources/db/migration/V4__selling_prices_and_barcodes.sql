-- Base-unit selling configuration only. No default prices, codes or stock.
-- V1-V3 remain immutable. Current price is the latest revision for shop/unit.
SET time_zone = '+00:00';

CREATE TABLE product_prices (
    id BIGINT NOT NULL AUTO_INCREMENT,
    shop_id BIGINT NOT NULL,
    product_unit_id BIGINT NOT NULL,
    product_version BIGINT NOT NULL,
    currency CHAR(3) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'INR',
    retail_amount DECIMAL(19,4) NOT NULL,
    wholesale_amount DECIMAL(19,4) NULL,
    tax_basis VARCHAR(9) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    reason VARCHAR(255) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    created_by BIGINT NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_product_prices_revision (shop_id, product_unit_id, product_version),
    KEY ix_product_prices_current (shop_id, product_unit_id, id),
    KEY ix_product_prices_unit (product_unit_id),
    KEY ix_product_prices_actor (created_by),
    CONSTRAINT fk_product_prices_shop FOREIGN KEY (shop_id) REFERENCES shops (id),
    CONSTRAINT fk_product_prices_unit FOREIGN KEY (product_unit_id) REFERENCES product_units (id),
    CONSTRAINT fk_product_prices_actor FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT ck_product_prices_version CHECK (product_version >= 0),
    CONSTRAINT ck_product_prices_currency CHECK (currency = 'INR'),
    CONSTRAINT ck_product_prices_retail CHECK (retail_amount >= 0),
    CONSTRAINT ck_product_prices_wholesale CHECK (wholesale_amount IS NULL OR wholesale_amount >= 0),
    CONSTRAINT ck_product_prices_tax_basis CHECK (tax_basis IN ('INCLUSIVE', 'EXCLUSIVE')),
    CONSTRAINT ck_product_prices_reason CHECK (CHAR_LENGTH(TRIM(reason)) > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE product_barcodes (
    id BIGINT NOT NULL AUTO_INCREMENT,
    product_unit_id BIGINT NOT NULL,
    barcode VARCHAR(100) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    `generated` BOOLEAN NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at DATETIME(6) NOT NULL,
    created_by BIGINT NOT NULL,
    deactivated_at DATETIME(6) NULL,
    deactivated_by BIGINT NULL,
    deactivation_reason VARCHAR(255) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_product_barcodes_code (barcode),
    KEY ix_product_barcodes_unit_active (product_unit_id, active, id),
    KEY ix_product_barcodes_actor (created_by),
    KEY ix_product_barcodes_deactivated_by (deactivated_by),
    CONSTRAINT fk_product_barcodes_unit FOREIGN KEY (product_unit_id) REFERENCES product_units (id),
    CONSTRAINT fk_product_barcodes_actor FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT fk_product_barcodes_deactivated_by FOREIGN KEY (deactivated_by) REFERENCES users (id),
    CONSTRAINT ck_product_barcodes_code CHECK (CHAR_LENGTH(barcode) BETWEEN 1 AND 100
        AND REGEXP_LIKE(LEFT(barcode, 1), '^[A-Za-z0-9]$', 'c')
        AND NOT REGEXP_LIKE(barcode, '[^A-Za-z0-9._/-]', 'c')),
    CONSTRAINT ck_product_barcodes_flags CHECK (`generated` IN (0, 1) AND active IN (0, 1)),
    CONSTRAINT ck_product_barcodes_state CHECK (
        (active = TRUE AND deactivated_at IS NULL AND deactivated_by IS NULL AND deactivation_reason IS NULL)
        OR (active = FALSE AND deactivated_at IS NOT NULL AND deactivated_by IS NOT NULL
            AND deactivation_reason IS NOT NULL AND CHAR_LENGTH(TRIM(deactivation_reason)) > 0
            AND deactivated_at >= created_at))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Services authenticate, then lock catalog_write_lock (shared for coherent reads,
-- exclusive for writes), resolve trusted shop/base unit, check product If-Match,
-- bump the product version and append audit in the same short transaction.
-- Runtime can INSERT prices, INSERT/UPDATE barcodes, and SELECT both tables.
-- No runtime price UPDATE/DELETE, barcode DELETE, or historical code reuse.
