CREATE TABLE categories (

                            id BIGINT NOT NULL AUTO_INCREMENT,

                            shop_id BIGINT NOT NULL,

                            name VARCHAR(100) NOT NULL,

                            description VARCHAR(500),

                            active BOOLEAN NOT NULL DEFAULT TRUE,

                            created_at DATETIME(6) NOT NULL
        DEFAULT CURRENT_TIMESTAMP(6),

                            updated_at DATETIME(6) NOT NULL
        DEFAULT CURRENT_TIMESTAMP(6)
        ON UPDATE CURRENT_TIMESTAMP(6),

                            CONSTRAINT pk_categories
                                PRIMARY KEY (id),

                            CONSTRAINT fk_categories_shop
                                FOREIGN KEY (shop_id)
                                    REFERENCES shops(id),

                            CONSTRAINT uk_categories_shop_name
                                UNIQUE (shop_id, name)

) ENGINE=InnoDB
DEFAULT CHARSET=utf8mb4
COLLATE=utf8mb4_0900_ai_ci;