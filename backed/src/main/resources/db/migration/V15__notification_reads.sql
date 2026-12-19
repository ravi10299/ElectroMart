CREATE TABLE notification_reads (

                                    shop_id BIGINT NOT NULL,

                                    user_id BIGINT NOT NULL,

                                    item_key VARCHAR(32) NOT NULL,

                                    version_key VARCHAR(160) NOT NULL,

                                    read_at DATETIME(6) NOT NULL
        DEFAULT CURRENT_TIMESTAMP(6),

                                    PRIMARY KEY (
                                                 shop_id,
                                                 user_id,
                                                 item_key
                                        ),

                                    FOREIGN KEY (
                                                 shop_id,
                                                 user_id
                                        )
                                        REFERENCES users(shop_id, id)

) ENGINE=InnoDB;


CREATE INDEX ix_notification_movement
    ON stock_movements(
                       shop_id,
                       product_id,
                       id
        );