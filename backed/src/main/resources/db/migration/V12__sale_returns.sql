CREATE TABLE sale_returns (

                              id BIGINT PRIMARY KEY AUTO_INCREMENT,

                              shop_id BIGINT NOT NULL,

                              sale_id BIGINT NOT NULL,

                              product_id BIGINT NOT NULL,

                              actor_id BIGINT NOT NULL,

                              request_id CHAR(36) NOT NULL,

                              quantity DECIMAL(12,3) NOT NULL,

                              amount DECIMAL(24,2) NOT NULL,

                              gst DECIMAL(24,2) NOT NULL,

                              adjusted DECIMAL(24,2) NOT NULL,

                              refund DECIMAL(24,2) NOT NULL,

                              mode VARCHAR(10) NOT NULL,

                              reason VARCHAR(200) NOT NULL,

                              movement_id BIGINT NULL UNIQUE,

                              created_at DATETIME(6)
        DEFAULT CURRENT_TIMESTAMP(6) NOT NULL,

                              UNIQUE (shop_id, request_id),

                              FOREIGN KEY (shop_id, sale_id)
                                  REFERENCES sales(shop_id, id),

                              FOREIGN KEY (sale_id, product_id)
                                  REFERENCES sale_items(sale_id, product_id),

                              FOREIGN KEY (shop_id, actor_id)
                                  REFERENCES users(shop_id, id),

                              FOREIGN KEY (movement_id)
                                  REFERENCES stock_movements(id),

                              CHECK (
                                  quantity > 0
                                      AND amount > 0
                                      AND gst >= 0
                                      AND gst <= amount
                                  ),

                              CHECK (
                                  adjusted >= 0
                                      AND refund >= 0
                                      AND adjusted + refund = amount
                                  ),

                              CHECK (mode IN ('CASH','UPI','CARD'))

) ENGINE=InnoDB;


CREATE OR REPLACE SQL SECURITY INVOKER VIEW credit_bills AS

SELECT

    s.shop_id,

    s.customer_id,

    s.id AS sale_id,

    s.created_at,

    s.grand_total -
    COALESCE(r.returned, 0) AS total,

    COALESCE(p.received, 0) -
    COALESCE(r.refunded, 0) AS paid,

    s.grand_total -
    COALESCE(p.received, 0) -
    COALESCE(r.reduced, 0) AS due

FROM sales s

         LEFT JOIN (

    SELECT
        shop_id,
        sale_id,
        SUM(amount) AS received

    FROM credit_payments

    GROUP BY shop_id, sale_id

) p

                   ON p.shop_id = s.shop_id
                       AND p.sale_id = s.id

         LEFT JOIN (

    SELECT
        shop_id,
        sale_id,
        SUM(amount) AS returned,
        SUM(refund) AS refunded,
        SUM(adjusted) AS reduced

    FROM sale_returns

    GROUP BY shop_id, sale_id

) r

                   ON r.shop_id = s.shop_id
                       AND r.sale_id = s.id

WHERE s.payment_mode = 'CREDIT'
  AND s.customer_id IS NOT NULL;