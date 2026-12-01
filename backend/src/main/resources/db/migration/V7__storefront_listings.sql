-- V7: opt-in public product publication and approved local image metadata.
-- Existing V1-V6 are immutable; no listing is published by migration.
-- These records are not shopping carts, order stock reservations or payments.
SET time_zone = '+00:00';

CREATE TABLE storefront_listings (
    id BIGINT NOT NULL AUTO_INCREMENT,
    shop_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    slug VARCHAR(120) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    short_description VARCHAR(240) NOT NULL DEFAULT '',
    description TEXT NOT NULL,
    featured BOOLEAN NOT NULL DEFAULT FALSE,
    published BOOLEAN NOT NULL DEFAULT FALSE,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    created_by BIGINT NOT NULL,
    updated_by BIGINT NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_storefront_shop_product (shop_id, product_id),
    UNIQUE KEY uq_storefront_shop_slug (shop_id, slug),
    KEY ix_storefront_published (shop_id, published, featured, id),
    KEY ix_storefront_product (product_id),
    KEY ix_storefront_created_by (created_by),
    KEY ix_storefront_updated_by (updated_by),
    CONSTRAINT fk_storefront_shop FOREIGN KEY (shop_id) REFERENCES shops (id),
    CONSTRAINT fk_storefront_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT fk_storefront_created_by FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT fk_storefront_updated_by FOREIGN KEY (updated_by) REFERENCES users (id),
    CONSTRAINT ck_storefront_slug CHECK (
        CHAR_LENGTH(slug) BETWEEN 3 AND 120
        AND REGEXP_LIKE(slug, '^[a-z0-9]+(-[a-z0-9]+)*$', 'c')
    ),
    CONSTRAINT ck_storefront_text CHECK (
        CHAR_LENGTH(short_description) <= 240
        AND CHAR_LENGTH(description) <= 5000
    ),
    CONSTRAINT ck_storefront_flags CHECK (featured IN (0, 1) AND published IN (0, 1)),
    CONSTRAINT ck_storefront_version CHECK (version >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Local approved media metadata only. Upload/storage processing is a separate
-- milestone. Paths cannot reference an external origin or traverse directories.
-- Position zero is the primary product image; at most eight ordered images.
CREATE TABLE product_images (
    id BIGINT NOT NULL AUTO_INCREMENT,
    listing_id BIGINT NOT NULL,
    asset_path VARCHAR(240) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    alt_text VARCHAR(180) NOT NULL,
    position TINYINT UNSIGNED NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_product_images_order (listing_id, position),
    UNIQUE KEY uq_product_images_asset (listing_id, asset_path),
    CONSTRAINT fk_product_images_listing FOREIGN KEY (listing_id) REFERENCES storefront_listings (id),
    CONSTRAINT ck_product_images_position CHECK (position BETWEEN 0 AND 7),
    CONSTRAINT ck_product_images_alt CHECK (CHAR_LENGTH(TRIM(alt_text)) BETWEEN 1 AND 180),
    CONSTRAINT ck_product_images_path CHECK (
        REGEXP_LIKE(asset_path,
          '^/product-images/[a-z0-9_-]+(/[a-z0-9_-]+)*[.](webp|png|jpg|jpeg|avif)$', 'c')
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Application may INSERT/UPDATE listings, INSERT/DELETE image metadata.
-- Never grant runtime DELETE on listings or mutating access on catalogue audits.