ALTER TABLE categories
    ADD CONSTRAINT uk_categories_shop_id
        UNIQUE (shop_id, id);

ALTER TABLE brands
    ADD CONSTRAINT uk_brands_shop_id
        UNIQUE (shop_id, id);

CREATE TABLE products (

                          id BIGINT NOT NULL AUTO_INCREMENT,

                          shop_id BIGINT NOT NULL,

                          category_id BIGINT NOT NULL,

                          brand_id BIGINT,

                          name VARCHAR(150) NOT NULL,

                          sku VARCHAR(60) NOT NULL,

                          barcode VARCHAR(64),

                          model_number VARCHAR(100),

                          description VARCHAR(500),

                          hsn_code VARCHAR(8),

                          gst_rate DECIMAL(5, 2) NOT NULL,

                          purchase_price DECIMAL(12, 2) NOT NULL,

                          retail_price DECIMAL(12, 2) NOT NULL,

                          wholesale_price DECIMAL(12, 2) NOT NULL,

                          mrp DECIMAL(12, 2) NOT NULL,

                          unit VARCHAR(20) NOT NULL,

                          low_stock_limit DECIMAL(12, 3) NOT NULL DEFAULT 0,

                          warranty_months INT NOT NULL DEFAULT 0,

                          active BOOLEAN NOT NULL DEFAULT TRUE,

                          created_at DATETIME(6) NOT NULL
        DEFAULT CURRENT_TIMESTAMP(6),

                          updated_at DATETIME(6) NOT NULL
        DEFAULT CURRENT_TIMESTAMP(6)
        ON UPDATE CURRENT_TIMESTAMP(6),

                          CONSTRAINT pk_products
                              PRIMARY KEY (id),

                          CONSTRAINT fk_products_shop
                              FOREIGN KEY (shop_id)
                                  REFERENCES shops(id),

                          CONSTRAINT fk_products_category
                              FOREIGN KEY (shop_id, category_id)
                                  REFERENCES categories(shop_id, id),

                          CONSTRAINT fk_products_brand
                              FOREIGN KEY (shop_id, brand_id)
                                  REFERENCES brands(shop_id, id),

                          CONSTRAINT uk_products_shop_sku
                              UNIQUE (shop_id, sku),

                          CONSTRAINT uk_products_shop_barcode
                              UNIQUE (shop_id, barcode),

                          CONSTRAINT chk_products_prices
                              CHECK (
                                  purchase_price >= 0
                                      AND wholesale_price >= 0
                                      AND retail_price >= wholesale_price
                                      AND mrp >= retail_price
                                  ),

                          CONSTRAINT chk_products_gst
                              CHECK (gst_rate >= 0 AND gst_rate <= 100),

                          CONSTRAINT chk_products_low_stock
                              CHECK (low_stock_limit >= 0),

                          CONSTRAINT chk_products_warranty
                              CHECK (warranty_months BETWEEN 0 AND 1200),

                          INDEX idx_products_shop_active
                              (shop_id, active, id)

) ENGINE=InnoDB
DEFAULT CHARSET=utf8mb4
COLLATE=utf8mb4_0900_ai_ci;