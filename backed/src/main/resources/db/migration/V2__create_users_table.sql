CREATE TABLE users (

                       id BIGINT NOT NULL AUTO_INCREMENT,

                       shop_id BIGINT NOT NULL,

                       full_name VARCHAR(100) NOT NULL,

                       email VARCHAR(150) NOT NULL,

                       password_hash VARCHAR(255) NOT NULL,

                       phone VARCHAR(20),

                       role VARCHAR(30) NOT NULL,

                       active BOOLEAN NOT NULL DEFAULT TRUE,

                       created_at DATETIME(6) NOT NULL
        DEFAULT CURRENT_TIMESTAMP(6),

                       updated_at DATETIME(6) NOT NULL
        DEFAULT CURRENT_TIMESTAMP(6)
        ON UPDATE CURRENT_TIMESTAMP(6),

                       CONSTRAINT pk_users
                           PRIMARY KEY (id),

                       CONSTRAINT uk_users_email
                           UNIQUE (email),

                       CONSTRAINT fk_users_shop
                           FOREIGN KEY (shop_id)
                               REFERENCES shops(id),

                       INDEX idx_users_shop_id (shop_id)

) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;