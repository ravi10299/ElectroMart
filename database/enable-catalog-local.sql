-- Run as the local DBA after V3 has been applied with the migration identity.
-- Existing database and application account passwords remain unchanged.
GRANT INSERT, UPDATE ON electromart_db.categories TO 'electromart_app'@'localhost';
GRANT INSERT, UPDATE ON electromart_db.brands TO 'electromart_app'@'localhost';
GRANT INSERT, UPDATE ON electromart_db.units TO 'electromart_app'@'localhost';
GRANT INSERT, UPDATE ON electromart_db.tax_rates TO 'electromart_app'@'localhost';
GRANT INSERT, UPDATE ON electromart_db.products TO 'electromart_app'@'localhost';
GRANT INSERT ON electromart_db.product_units TO 'electromart_app'@'localhost';

-- SELECT ... FOR UPDATE needs a write privilege in MySQL8.0. This dedicated
-- table has only a constant id=1 column, so it cannot change any shop metadata.
GRANT UPDATE ON electromart_db.catalog_write_lock TO 'electromart_app'@'localhost';

-- No DELETE, DDL, shop/role writes or mutation of existing audit history.
