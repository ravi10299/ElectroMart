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
-- With partial_revokes OFF, '_' is a database-grant wildcard even inside
-- backticks. Escape it only in that mode; ON compares schema names literally.
-- CHAR(92) supplies the backslash independently of NO_BACKSLASH_ESCAPES.
SET @electromart_grant_schema = IF(
    @@GLOBAL.partial_revokes,
    'electromart_db',
    CONCAT('electromart', CHAR(92), '_db')
);

SET @electromart_grant_sql = CONCAT(
    'GRANT SELECT ON `', @electromart_grant_schema,
    '`.* TO ''electromart_app''@''localhost'''
);
PREPARE electromart_grant_statement FROM @electromart_grant_sql;
EXECUTE electromart_grant_statement;
DEALLOCATE PREPARE electromart_grant_statement;

SET @electromart_grant_sql = CONCAT(
    'GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, REFERENCES ON `',
    @electromart_grant_schema,
    '`.* TO ''electromart_migrator''@''localhost'''
);
PREPARE electromart_grant_statement FROM @electromart_grant_sql;
EXECUTE electromart_grant_statement;
DEALLOCATE PREPARE electromart_grant_statement;

SET @electromart_grant_schema = NULL;
SET @electromart_grant_sql = NULL;

-- CREATE USER IF NOT EXISTS is repeatable and does not reset an old password.
-- For accounts that already exist, use their current passwords and review their
-- prior grants separately: this script adds grants, it does not revoke old ones.
