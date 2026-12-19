CREATE TABLE shops (

                       id BIGINT NOT NULL AUTO_INCREMENT,

                       shop_code VARCHAR(30) NOT NULL,
                       shop_name VARCHAR(150) NOT NULL,

                       owner_name VARCHAR(100),

                       email VARCHAR(150),
                       phone VARCHAR(20),

                       gstin VARCHAR(15),

                       address VARCHAR(255),
                       city VARCHAR(100),
                       state VARCHAR(100),
                       pin_code VARCHAR(10),

                       active BOOLEAN NOT NULL DEFAULT TRUE,

                       created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),

                       updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
        ON UPDATE CURRENT_TIMESTAMP(6),

                       CONSTRAINT pk_shops PRIMARY KEY (id),

                       CONSTRAINT uk_shops_shop_code UNIQUE (shop_code)

) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;