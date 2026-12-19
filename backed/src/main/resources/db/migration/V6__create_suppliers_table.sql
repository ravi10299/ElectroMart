CREATE TABLE suppliers (

                           id BIGINT NOT NULL AUTO_INCREMENT,

                           shop_id BIGINT NOT NULL,

                           supplier_code VARCHAR(30) NOT NULL,

                           company_name VARCHAR(150) NOT NULL,

                           contact_person VARCHAR(100),

                           phone VARCHAR(20),

                           email VARCHAR(150),

                           gstin VARCHAR(15),

                           pan VARCHAR(10),

                           address VARCHAR(255),

                           city VARCHAR(100),

                           state VARCHAR(100),

                           pin_code VARCHAR(6),

                           opening_balance DECIMAL(12, 2) NOT NULL DEFAULT 0,

                           credit_limit DECIMAL(12, 2),

                           payment_terms_days INT NOT NULL DEFAULT 0,

                           active BOOLEAN NOT NULL DEFAULT TRUE,

                           created_at DATETIME(6) NOT NULL
        DEFAULT CURRENT_TIMESTAMP(6),

                           updated_at DATETIME(6) NOT NULL
        DEFAULT CURRENT_TIMESTAMP(6)
        ON UPDATE CURRENT_TIMESTAMP(6),

                           CONSTRAINT pk_suppliers
                               PRIMARY KEY (id),

                           CONSTRAINT fk_suppliers_shop
                               FOREIGN KEY (shop_id)
                                   REFERENCES shops(id),

                           CONSTRAINT uk_suppliers_shop_code
                               UNIQUE (shop_id, supplier_code),

                           CONSTRAINT uk_suppliers_shop_id
                               UNIQUE (shop_id, id),

                           CONSTRAINT chk_suppliers_opening_balance
                               CHECK (opening_balance >= 0),

                           CONSTRAINT chk_suppliers_credit_limit
                               CHECK (credit_limit IS NULL OR credit_limit >= 0),

                           CONSTRAINT chk_suppliers_payment_terms
                               CHECK (payment_terms_days BETWEEN 0 AND 365),

                           INDEX idx_suppliers_shop_active
                               (shop_id, active, id)

) ENGINE=InnoDB
DEFAULT CHARSET=utf8mb4
COLLATE=utf8mb4_0900_ai_ci;