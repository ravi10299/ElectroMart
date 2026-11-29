# ElectroMart database
MySQL / InnoDB / utf8mb4 / UTC. Database: electromart_db.

Authoritative schema migrations will live in backend/src/main/resources/db/migration, using Flyway versioned files (V1__initial_schema.sql etc.). This directory is reserved for operational scripts and documentation, not a competing schema. Do not modify applied migrations; add a new version. Configure credentials through environment variables or external secret configuration; never commit passwords. Use separate development/test/production databases and least-privilege accounts. Validate migrations and restore on disposable MySQL before production; use Hibernate schema validation rather than automatic production schema updates. Back up before upgrades and plan forward fixes or tested recovery.

See [database design](../docs/DATABASE_DESIGN.md) and [ER diagrams](../docs/ER_DIAGRAM.md). No SQL migrations or database instance have been created yet.
