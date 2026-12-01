-- Run as the local DBA after V4 has been applied with the migration identity.
-- Existing authentication/catalogue grants, data and passwords are preserved.
GRANT INSERT ON electromart_db.product_prices TO 'electromart_app'@'localhost';
GRANT INSERT, UPDATE ON electromart_db.product_barcodes TO 'electromart_app'@'localhost';

-- Schema SELECT and catalogue product/coordination grants already exist.
-- Price revisions are append-only: no UPDATE or DELETE on product_prices.
-- No barcode DELETE, DDL, shop/role edits or audit-history edits are granted.
