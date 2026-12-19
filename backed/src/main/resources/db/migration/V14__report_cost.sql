ALTER TABLE sale_items
    ADD COLUMN cost_at_sale DECIMAL(12,2) NULL;


CREATE TRIGGER trg_sale_cost

    BEFORE INSERT ON sale_items

    FOR EACH ROW

    SET NEW.cost_at_sale = (

    SELECT p.purchase_price

    FROM products p

    WHERE p.shop_id = NEW.shop_id

    AND p.id = NEW.product_id
);


CREATE INDEX ix_sales_report

    ON sales(
             shop_id,
             created_at
        );


CREATE INDEX ix_return_report

    ON sale_returns(
                    shop_id,
                    created_at
        );