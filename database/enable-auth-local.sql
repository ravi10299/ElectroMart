-- Run inside mysql as the local DBA from the repository root, after Flyway has
-- created V1/V2 tables. Existing account passwords are not changed.
-- Table-level grants name the exact database/table; '_' is not a wildcard here.
GRANT UPDATE ON electromart_db.users TO 'electromart_app'@'localhost';
GRANT INSERT, UPDATE ON electromart_db.auth_sessions TO 'electromart_app'@'localhost';
GRANT INSERT, UPDATE ON electromart_db.refresh_tokens TO 'electromart_app'@'localhost';
GRANT INSERT ON electromart_db.audit_logs TO 'electromart_app'@'localhost';

-- No runtime user/role/shop creation, DDL, or audit UPDATE/DELETE is granted.
-- First Admin provisioning uses the separate local migration identity.
