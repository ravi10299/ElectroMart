CREATE TABLE credit_payments (

                                 id BIGINT PRIMARY KEY AUTO_INCREMENT,

                                 shop_id BIGINT NOT NULL,

                                 sale_id BIGINT NOT NULL,

                                 collected_by BIGINT NOT NULL,

                                 request_id CHAR(36) NOT NULL,

                                 amount DECIMAL(14,2) NOT NULL,

                                 mode VARCHAR(10) NOT NULL,

                                 created_at DATETIME(6)
        NOT NULL DEFAULT CURRENT_TIMESTAMP(6),

                                 UNIQUE (shop_id, request_id),

                                 FOREIGN KEY (shop_id, sale_id)
                                     REFERENCES sales(shop_id, id),

                                 FOREIGN KEY (shop_id, collected_by)
                                     REFERENCES users(shop_id, id),

                                 CHECK (amount > 0),

                                 CHECK (mode IN ('CASH','UPI','CARD'))

) ENGINE=InnoDB;


CREATE INDEX ix_sales_credit
    ON sales(shop_id, payment_mode, customer_id);


CREATE SQL SECURITY INVOKER VIEW credit_bills AS

SELECT
    s.shop_id,

    s.customer_id,

    s.id AS sale_id,

    s.created_at,

    s.grand_total AS total,

    COALESCE(SUM(p.amount), 0) AS paid,

    s.grand_total -
    COALESCE(SUM(p.amount), 0) AS due

FROM sales s

         LEFT JOIN credit_payments p
                   ON p.shop_id = s.shop_id
                       AND p.sale_id = s.id

WHERE s.payment_mode = 'CREDIT'

  AND s.customer_id IS NOT NULL

GROUP BY
    s.shop_id,
    s.customer_id,
    s.id,
    s.created_at,
    s.grand_total;