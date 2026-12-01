-- Supplier master plus goods-receipt inventory posting only.
-- Not a statutory GST purchase invoice, payable or payment ledger.
-- Historical migrations V1-V5 must not be edited. Existing stock movement rows survive.
SET time_zone = '+00:00';

CREATE TABLE suppliers (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(200) NOT NULL,
    phone VARCHAR(30) NULL,
    gstin VARCHAR(15) CHARACTER SET ascii COLLATE ascii_bin NULL,
    address VARCHAR(500) NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    created_by BIGINT NULL,
    updated_by BIGINT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_suppliers_gstin (gstin),
    KEY ix_suppliers_name (name),
    KEY ix_suppliers_active_id (active,id),
    KEY ix_suppliers_created_by (created_by),
    KEY ix_suppliers_updated_by (updated_by),
    CONSTRAINT fk_suppliers_created_by FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT fk_suppliers_updated_by FOREIGN KEY (updated_by) REFERENCES users (id),
    CONSTRAINT ck_suppliers_name CHECK (CHAR_LENGTH(TRIM(name)) BETWEEN 1 AND 200),
    CONSTRAINT ck_suppliers_phone CHECK (phone IS NULL OR CHAR_LENGTH(TRIM(phone)) BETWEEN 7 AND 30),
    CONSTRAINT ck_suppliers_gstin CHECK (gstin IS NULL OR REGEXP_LIKE(gstin, '^[A-Z0-9]{15}$', 'c')),
    CONSTRAINT ck_suppliers_address CHECK (address IS NULL OR CHAR_LENGTH(TRIM(address)) BETWEEN 1 AND 500),
    CONSTRAINT ck_suppliers_flags CHECK (active IN (0,1) AND version >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE goods_receipts (
    id BIGINT NOT NULL AUTO_INCREMENT,
    shop_id BIGINT NOT NULL,
    supplier_id BIGINT NOT NULL,
    supplier_name VARCHAR(200) NOT NULL,
    document_reference VARCHAR(100) NOT NULL,
    document_date DATE NOT NULL,
    actor_id BIGINT NOT NULL,
    request_key CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    request_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    total_cost DECIMAL(19,4) NOT NULL,
    line_count INT NOT NULL,
    posted_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_goods_receipts_document (shop_id,supplier_id,document_reference),
    UNIQUE KEY uq_goods_receipts_request (shop_id,actor_id,request_key),
    KEY ix_goods_receipts_supplier (supplier_id),
    KEY ix_goods_receipts_actor (actor_id),
    KEY ix_goods_receipts_history (shop_id,id),
    CONSTRAINT fk_goods_receipts_shop FOREIGN KEY (shop_id) REFERENCES shops (id),
    CONSTRAINT fk_goods_receipts_supplier FOREIGN KEY (supplier_id) REFERENCES suppliers (id),
    CONSTRAINT fk_goods_receipts_actor FOREIGN KEY (actor_id) REFERENCES users (id),
    CONSTRAINT ck_goods_receipts_values CHECK (
        CHAR_LENGTH(TRIM(supplier_name)) > 0 AND
        CHAR_LENGTH(TRIM(document_reference)) > 0 AND
        total_cost >= 0 AND line_count BETWEEN 1 AND 50
        AND document_date >= '1000-01-01')
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE goods_receipt_lines (
    id BIGINT NOT NULL AUTO_INCREMENT,
    receipt_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    sku_snapshot VARCHAR(80) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    product_name_snapshot VARCHAR(200) NOT NULL,
    unit_code_snapshot VARCHAR(30) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    quantity DECIMAL(19,6) NOT NULL,
    unit_cost DECIMAL(19,4) NOT NULL,
    line_total DECIMAL(19,4) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_goods_receipt_lines_product (receipt_id,product_id),
    KEY ix_goods_receipt_lines_product (product_id),
    CONSTRAINT fk_goods_receipt_lines_receipt FOREIGN KEY (receipt_id) REFERENCES goods_receipts (id),
    CONSTRAINT fk_goods_receipt_lines_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT ck_goods_receipt_lines_amount CHECK (
        quantity > 0 AND unit_cost >= 0 AND line_total >= 0 AND
        CHAR_LENGTH(TRIM(product_name_snapshot)) > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- V5 movements had only adjustment_id. Preserve that FK/index/rows and allow a separate,
-- immutable source reference for each positive purchase receipt line.
ALTER TABLE stock_movements
    MODIFY COLUMN adjustment_id BIGINT NULL,
    ADD COLUMN receipt_line_id BIGINT NULL,
    ADD UNIQUE KEY uq_stock_movements_receipt_line (receipt_line_id),
    ADD CONSTRAINT fk_stock_movements_receipt_line
        FOREIGN KEY (receipt_line_id) REFERENCES goods_receipt_lines (id),
    ADD CONSTRAINT ck_stock_movements_one_source
        CHECK ((adjustment_id IS NOT NULL AND receipt_line_id IS NULL)
            OR (adjustment_id IS NULL AND receipt_line_id IS NOT NULL));

-- V6 contains no demo supplier, costs or goods receipt.
-- Runtime: suppliers INSERT/UPDATE; goods_receipts, goods_receipt_lines and movement INSERT only.
-- A received stock line is not a legal invoice, GST calculation or payable accounting entry.
