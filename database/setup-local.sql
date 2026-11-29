-- Run once from the repository root inside the MySQL client as a local DBA:
--   source database/setup-local.sql
-- This creates only the database and its two local accounts. Flyway owns tables.
-- MySQL prints a generated password for each newly created account. Save it
-- privately; do not copy those result rows into Git, screenshots or chat.
-- Existing data and existing account passwords are preserved.

CREATE DATABASE IF NOT EXISTS electromart_db
    CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE USER IF NOT EXISTS 'electromart_app'@'localhost'
    IDENTIFIED BY RANDOM PASSWORD;
CREATE USER IF NOT EXISTS 'electromart_migrator'@'localhost'
    IDENTIFIED BY RANDOM PASSWORD;

-- The foundation has only a health/read path. Later modules add narrow,
-- table-specific write grants; do not grant runtime DDL or audit deletion.
GRANT SELECT ON electromart_db.* TO 'electromart_app'@'localhost';

GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, REFERENCES
    ON electromart_db.* TO 'electromart_migrator'@'localhost';

-- CREATE USER IF NOT EXISTS is repeatable and does not reset an old password.
-- For accounts that already exist, use their current passwords and review their
-- prior grants separately: this script adds grants, it does not revoke old ones.
