CREATE TABLE shop_expenses (

                               id BIGINT PRIMARY KEY AUTO_INCREMENT,

                               shop_id BIGINT NOT NULL,

                               actor_id BIGINT NOT NULL,

                               request_id CHAR(36) NOT NULL,

                               spent_on DATE NOT NULL,

                               category VARCHAR(24) NOT NULL,

                               amount DECIMAL(14,2) NOT NULL,

                               mode VARCHAR(10) NOT NULL,

                               note VARCHAR(200) NOT NULL,

                               created_at DATETIME(6)
        DEFAULT CURRENT_TIMESTAMP(6) NOT NULL,

                               void_by BIGINT NULL,

                               void_reason VARCHAR(200) NULL,

                               void_at DATETIME(6) NULL,

                               UNIQUE (shop_id, request_id),

                               FOREIGN KEY (shop_id, actor_id)
                                   REFERENCES users(shop_id, id),

                               FOREIGN KEY (shop_id, void_by)
                                   REFERENCES users(shop_id, id),

                               CHECK (
                                   amount > 0
                                       AND mode IN ('CASH','UPI','CARD')
                                   )

) ENGINE=InnoDB;


CREATE INDEX ix_expense_date

    ON shop_expenses(
                     shop_id,
                     spent_on,
                     id
        );