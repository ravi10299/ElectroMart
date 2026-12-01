-- Apply after Flyway V6 as local MySQL DBA, from the repository root.
-- Keep all existing app/migrator/Admin credentials and prior grants unchanged.
GRANT INSERT, UPDATE ON electromart_db.suppliers TO 'electromart_app'@'localhost';
-- No DELETE, DDL or mutation of audit history.
