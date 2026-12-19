ALTER TABLE stock_movements

    ADD COLUMN reason VARCHAR(250),

    ADD COLUMN request_id VARCHAR(36),

    ADD CONSTRAINT uk_stock_movements_request
        UNIQUE (shop_id, request_id),

    ADD CONSTRAINT chk_stock_movements_manual
        CHECK (
            movement_type NOT IN (
                'OPENING_STOCK',
                'ADJUSTMENT_IN',
                'ADJUSTMENT_OUT'
            )
            OR (
                purchase_id IS NULL
                AND reason IS NOT NULL
                AND CHAR_LENGTH(TRIM(reason)) > 0
                AND request_id IS NOT NULL
                AND (
                    (
                        movement_type IN (
                            'OPENING_STOCK',
                            'ADJUSTMENT_IN'
                        )
                        AND quantity_change > 0
                    )
                    OR (
                        movement_type = 'ADJUSTMENT_OUT'
                        AND quantity_change < 0
                    )
                )
            )
        );