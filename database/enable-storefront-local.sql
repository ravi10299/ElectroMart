-- Apply only AFTER Flyway V7 has completed, as a local DBA.
-- Existing shop/Admin/migrator credentials and all V1-V6 records remain unchanged.
GRANT INSERT, UPDATE ON electromart_db.storefront_listings TO 'electromart_app'@'localhost';
GRANT INSERT, DELETE ON electromart_db.product_images TO 'electromart_app'@'localhost';

-- All tables have existing schema-level SELECT permission for the app account.
-- Do not grant DELETE on storefront_listings, audit_logs, or product_prices.
-- This grants metadata writes only; no public upload, purchase, or order writes.
