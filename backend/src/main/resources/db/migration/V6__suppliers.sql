-- Supplier directory for the single-shop ElectroMart deployment.
-- No real or demo supplier is seeded. Applied V1-V5 remain unchanged.
SET time_zone = '+00:00';

CREATE TABLE suppliers (
    id BIGINT NOT NULL AUTO_INCREMENT,
    shop_id BIGINT NOT NULL,
    name VARCHAR(200) NOT NULL,
    phone VARCHAR(30) NULL,
    gstin VARCHAR(15) CHARACTER SET ascii COLLATE ascii_bin NULL,
    address VARCHAR(500) NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    created_by BIGINT NOT NULL,
    updated_by BIGINT NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_suppliers_shop_name (shop_id,name),
    UNIQUE KEY uq_suppliers_shop_gstin (shop_id,gstin),
    KEY ix_suppliers_shop_active_id (shop_id,active,id),
    KEY ix_suppliers_created_by (created_by),
    KEY ix_suppliers_updated_by (updated_by),
    CONSTRAINT fk_suppliers_shop FOREIGN KEY (shop_id) REFERENCES shops (id),
    CONSTRAINT fk_suppliers_created_by FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT fk_suppliers_updated_by FOREIGN KEY (updated_by) REFERENCES users (id),
    CONSTRAINT ck_suppliers_name CHECK (CHAR_LENGTH(TRIM(name)) > 0),
    CONSTRAINT ck_suppliers_phone CHECK (phone IS NULL OR CHAR_LENGTH(TRIM(phone)) BETWEEN 6 AND 30),
    CONSTRAINT ck_suppliers_gstin CHECK (gstin IS NULL OR REGEXP_LIKE(gstin,
        '^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][0-9A-Z]Z[0-9A-Z]$', 'c')),
    CONSTRAINT ck_suppliers_address CHECK (address IS NULL OR CHAR_LENGTH(TRIM(address)) > 0),
    CONSTRAINT ck_suppliers_flags CHECK (active IN (0,1) AND version >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Runtime uses schema SELECT plus INSERT/UPDATE grants only.
-- Deactivate instead of deleting; future purchases will FK suppliers.id.
