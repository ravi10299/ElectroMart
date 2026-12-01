-- Execute as local DBA only after Flyway V5 has been applied.
-- Existing app, migrator, Admin passwords and historical records are retained.
GRANT INSERT, UPDATE ON electromart_db.stock_balances TO 'electromart_app'@'localhost';
GRANT INSERT ON electromart_db.stock_adjustments TO 'electromart_app'@'localhost';
GRANT INSERT ON electromart_db.stock_movements TO 'electromart_app'@'localhost';

-- Never grant runtime DELETE/UPDATE on movement or adjustment ledgers.
-- No direct stock INSERT/UPDATE in the application's public API outside counted adjustments.
