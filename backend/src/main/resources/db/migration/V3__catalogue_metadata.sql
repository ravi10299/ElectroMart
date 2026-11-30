-- Catalogue metadata only. No stock, prices, barcodes, tax assumptions or demo products.
-- Keep V1/V2 unchanged. Every new table uses InnoDB and restricts referenced deletes.
SET time_zone = '+00:00';

-- A constant singleton coordinates short master-data writes across processes.
-- Runtime UPDATE permission on this table allows SELECT ... FOR UPDATE without
-- granting UPDATE on shops. The sole column cannot change from its fixed value.
CREATE TABLE catalog_write_lock (
    id BIGINT NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT ck_catalog_write_lock_singleton CHECK (id = 1)
) ENGINE=InnoDB;
INSERT INTO catalog_write_lock (id) VALUES (1);

CREATE TABLE categories (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(150) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    created_by BIGINT NULL,
    updated_by BIGINT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_categories_name (name),
    KEY ix_categories_active_id (active, id),
    KEY ix_categories_created_by (created_by),
    KEY ix_categories_updated_by (updated_by),
    CONSTRAINT fk_categories_created_by FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT fk_categories_updated_by FOREIGN KEY (updated_by) REFERENCES users (id),
    CONSTRAINT ck_categories_name CHECK (CHAR_LENGTH(TRIM(name)) > 0),
    CONSTRAINT ck_categories_active CHECK (active IN (0, 1)),
    CONSTRAINT ck_categories_version CHECK (version >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE brands (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(150) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    created_by BIGINT NULL,
    updated_by BIGINT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_brands_name (name),
    KEY ix_brands_active_id (active, id),
    KEY ix_brands_created_by (created_by),
    KEY ix_brands_updated_by (updated_by),
    CONSTRAINT fk_brands_created_by FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT fk_brands_updated_by FOREIGN KEY (updated_by) REFERENCES users (id),
    CONSTRAINT ck_brands_name CHECK (CHAR_LENGTH(TRIM(name)) > 0),
    CONSTRAINT ck_brands_active CHECK (active IN (0, 1)),
    CONSTRAINT ck_brands_version CHECK (version >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE units (
    id BIGINT NOT NULL AUTO_INCREMENT,
    code VARCHAR(30) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    name VARCHAR(100) NOT NULL,
    fractional BOOLEAN NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    created_by BIGINT NULL,
    updated_by BIGINT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_units_code (code),
    KEY ix_units_active_id (active, id),
    KEY ix_units_created_by (created_by),
    KEY ix_units_updated_by (updated_by),
    CONSTRAINT fk_units_created_by FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT fk_units_updated_by FOREIGN KEY (updated_by) REFERENCES users (id),
    CONSTRAINT ck_units_code CHECK (REGEXP_LIKE(code, '^[A-Z0-9][A-Z0-9._-]{0,29}$', 'c')),
    CONSTRAINT ck_units_name CHECK (CHAR_LENGTH(TRIM(name)) > 0),
    CONSTRAINT ck_units_flags CHECK (active IN (0, 1) AND fractional IN (0, 1)),
    CONSTRAINT ck_units_version CHECK (version >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE tax_rates (
    id BIGINT NOT NULL AUTO_INCREMENT,
    code VARCHAR(50) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    rate DECIMAL(7,4) NOT NULL,
    effective_from DATE NOT NULL,
    effective_to DATE NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    created_by BIGINT NULL,
    updated_by BIGINT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_tax_rates_code_from (code, effective_from),
    KEY ix_tax_rates_active_id (active, id),
    KEY ix_tax_rates_effective_from (effective_from),
    KEY ix_tax_rates_created_by (created_by),
    KEY ix_tax_rates_updated_by (updated_by),
    CONSTRAINT fk_tax_rates_created_by FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT fk_tax_rates_updated_by FOREIGN KEY (updated_by) REFERENCES users (id),
    CONSTRAINT ck_tax_rates_code CHECK (REGEXP_LIKE(code, '^[A-Z0-9][A-Z0-9._-]{0,49}$', 'c')),
    CONSTRAINT ck_tax_rates_rate CHECK (rate BETWEEN 0 AND 100),
    CONSTRAINT ck_tax_rates_dates CHECK (effective_from >= '1000-01-01'
        AND (effective_to IS NULL OR effective_to >= effective_from)),
    CONSTRAINT ck_tax_rates_active CHECK (active IN (0, 1)),
    CONSTRAINT ck_tax_rates_version CHECK (version >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE products (
    id BIGINT NOT NULL AUTO_INCREMENT,
    sku VARCHAR(80) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    name VARCHAR(200) NOT NULL,
    category_id BIGINT NOT NULL,
    brand_id BIGINT NULL,
    base_unit_id BIGINT NOT NULL,
    tax_rate_id BIGINT NOT NULL,
    hsn VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT '',
    warranty_months INT NOT NULL DEFAULT 0,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    created_by BIGINT NULL,
    updated_by BIGINT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_products_sku (sku),
    KEY ix_products_name (name),
    KEY ix_products_active_id (active, id),
    KEY ix_products_category_active (category_id, active),
    KEY ix_products_brand_active (brand_id, active),
    KEY ix_products_unit_active (base_unit_id, active),
    KEY ix_products_tax_active (tax_rate_id, active),
    KEY ix_products_created_by (created_by),
    KEY ix_products_updated_by (updated_by),
    CONSTRAINT fk_products_category FOREIGN KEY (category_id) REFERENCES categories (id),
    CONSTRAINT fk_products_brand FOREIGN KEY (brand_id) REFERENCES brands (id),
    CONSTRAINT fk_products_unit FOREIGN KEY (base_unit_id) REFERENCES units (id),
    CONSTRAINT fk_products_tax FOREIGN KEY (tax_rate_id) REFERENCES tax_rates (id),
    CONSTRAINT fk_products_created_by FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT fk_products_updated_by FOREIGN KEY (updated_by) REFERENCES users (id),
    CONSTRAINT ck_products_sku CHECK (REGEXP_LIKE(sku, '^[A-Z0-9][A-Z0-9._/-]{0,79}$', 'c')),
    CONSTRAINT ck_products_name CHECK (CHAR_LENGTH(TRIM(name)) > 0),
    CONSTRAINT ck_products_hsn CHECK (hsn = '' OR REGEXP_LIKE(hsn, '^[0-9]{1,20}$', 'c')),
    CONSTRAINT ck_products_warranty CHECK (warranty_months BETWEEN 0 AND 1200),
    CONSTRAINT ck_products_active CHECK (active IN (0, 1)),
    CONSTRAINT ck_products_version CHECK (version >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE product_units (
    id BIGINT NOT NULL AUTO_INCREMENT,
    product_id BIGINT NOT NULL,
    unit_id BIGINT NOT NULL,
    factor DECIMAL(19,6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_product_units_product_unit (product_id, unit_id),
    KEY ix_product_units_unit (unit_id),
    CONSTRAINT fk_product_units_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT fk_product_units_unit FOREIGN KEY (unit_id) REFERENCES units (id),
    CONSTRAINT ck_product_units_factor CHECK (factor > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Convenience units only. No conversion between these units is assumed.
INSERT INTO units (code, name, fractional) VALUES
    ('PCS', 'Pieces', FALSE),
    ('MTR', 'Metre', TRUE),
    ('BOX', 'Box', FALSE);

-- Services serialize master writes on catalog_write_lock and enforce:
-- * product base_unit_id immutable; one implicit base product_unit with factor1;
-- * active references on creation/change and no deactivation of active dependencies;
-- * referenced unit/tax semantics cannot be changed, and audit commits atomically.
-- Additional unit conversions, product_prices and product_barcodes require later migrations/APIs.
