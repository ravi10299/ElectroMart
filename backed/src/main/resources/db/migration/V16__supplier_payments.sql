CREATE TABLE ap_invoices (
                             id BIGINT PRIMARY KEY AUTO_INCREMENT,
                             shop_id BIGINT NOT NULL,
                             supplier_id BIGINT NOT NULL,
                             supplier_name VARCHAR(160) NOT NULL,
                             invoice_no VARCHAR(80) NOT NULL,
                             invoice_date DATE NOT NULL,
                             total DECIMAL(14,2) NOT NULL,
                             prior_paid DECIMAL(14,2) NOT NULL,
                             source_type VARCHAR(20) NOT NULL,
                             source_id BIGINT NULL,
                             created_by BIGINT NOT NULL,
                             created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
                             UNIQUE (shop_id,id),
                             UNIQUE (shop_id,supplier_id,invoice_no),
                             UNIQUE (shop_id,source_type,source_id),
                             CHECK (total>0 AND prior_paid>=0 AND prior_paid<=total),
                             FOREIGN KEY (shop_id,created_by) REFERENCES users(shop_id,id)
) ENGINE=InnoDB;

CREATE TABLE ap_payments (
                             id BIGINT PRIMARY KEY AUTO_INCREMENT,
                             shop_id BIGINT NOT NULL,
                             invoice_id BIGINT NOT NULL,
                             actor_id BIGINT NOT NULL,
                             request_id CHAR(36) NOT NULL,
                             amount DECIMAL(14,2) NOT NULL,
                             mode VARCHAR(10) NOT NULL,
                             reference_no VARCHAR(80) NULL,
                             balance_after DECIMAL(14,2) NOT NULL,
                             paid_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
                             UNIQUE (shop_id,request_id),
                             UNIQUE (shop_id,reference_no),
                             CHECK (amount>0 AND balance_after>=0),
                             CHECK (mode IN ('CASH','UPI','BANK')),
                             CHECK (mode='CASH' OR reference_no IS NOT NULL),
                             FOREIGN KEY (shop_id,invoice_id) REFERENCES ap_invoices(shop_id,id),
                             FOREIGN KEY (shop_id,actor_id) REFERENCES users(shop_id,id)
) ENGINE=InnoDB;