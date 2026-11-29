# ElectroMart database
MySQL / InnoDB / utf8mb4 / UTC. Database: electromart_db.

Authoritative schema migrations will live in backend/src/main/resources/db/migration, using Flyway versioned files (V1__initial_schema.sql etc.). This directory is reserved for operational scripts and documentation, not a competing schema. Do not modify applied migrations; add a new version. Configure credentials through environment variables or external secret configuration; never commit passwords. Use separate development/test/production databases and least-privilege accounts. Validate migrations and restore on disposable MySQL before production; use Hibernate schema validation rather than automatic production schema updates. Back up before upgrades and plan forward fixes or tested recovery.

## Initial implementation

`V1__identity_foundation.sql` creates nine identity/session/audit tables; `V2__seed_builtin_permissions.sql` seeds three roles and their explicit permissions. No staff account, password, shop or business data is seeded. The full business schema remains design work. Application locking and authentication services are still required to enforce the security flows.

For the existing Windows MySQL installation, run [setup-local.sql](setup-local.sql) inside the MySQL client as described in [development setup](../docs/DEVELOPMENT_SETUP.md). It creates `electromart_db` and separate local application/migration accounts, prints newly generated passwords locally, and preserves existing data/passwords. It is operational setup, not a second source of table DDL. The runtime account is read-only for this foundation; future features need specific table-level write grants without audit mutation privileges.

The startup migration credentials are a local-development convenience. Before production, separate migration execution from the runtime process and provision its narrower credentials, TLS and security implementation.

See [database design](../docs/DATABASE_DESIGN.md) and [ER diagrams](../docs/ER_DIAGRAM.md). Creating these files does not create a database on the user's Windows machine; follow the setup guide locally.
