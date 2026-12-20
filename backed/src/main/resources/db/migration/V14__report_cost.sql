ALTER TABLE sale_items
    ADD COLUMN IF NOT EXISTS cost_at_sale DECIMAL(12,2) NULL;


-- TiDB has no triggers; PosService snapshots cost_at_sale on insert.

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
