# ElectroMart database
MySQL / InnoDB / utf8mb4 / UTC. Database: electromart_db.

Authoritative schema migrations live in backend/src/main/resources/db/migration as versioned Flyway files. This directory contains operational scripts, not a competing schema. Keep applied migrations immutable; configure credentials externally and separate development/test/production identities. Validate upgrades and recovery on disposable MySQL before production.

## Implemented migrations

`V1__identity_foundation.sql` creates nine identity/session/audit tables; `V2__seed_builtin_permissions.sql` seeds three roles and their explicit permissions. V3 adds categories, brands, units, tax_rates, products and product_units, plus the constant-row catalog_write_lock table. PCS/MTR/BOX are seeded as units; no conversion between them is assumed. No staff account, password, shop, product or tax rate is seeded. Transactional authentication services implement login lockout, session rotation and revocation. Catalogue mutations and audit history commit together. Prices, additional conversions, barcodes and transactional business tables remain pending. Applied V1/V2 were not edited.

For a new Windows installation, [setup-local.sql](setup-local.sql) creates `electromart_db` and separate local application/migration accounts, prints newly generated passwords locally, and preserves existing data/passwords. After the non-web migration command creates the tables, [enable-auth-local.sql](enable-auth-local.sql) adds runtime UPDATE on users, INSERT/UPDATE on sessions/refresh tokens and INSERT on audit logs. After V3 exists, [enable-catalog-local.sql](enable-catalog-local.sql) adds INSERT/UPDATE on five catalogue masters, INSERT on product_units and UPDATE on the dedicated constant coordination table. The last grant permits MySQL locking reads without granting shop updates. Existing authenticated installations need the V3 migration and catalogue grant script only. Runtime user/role/shop creation, DDL and audit UPDATE/DELETE remain unavailable. First Admin provisioning uses the migration identity in a local command. Follow [development setup](../docs/DEVELOPMENT_SETUP.md) for ordering.

The startup migration credentials are a local-development convenience. Before production, separate migration execution from the runtime process and provision its narrower credentials, TLS and security implementation.

See [database design](../docs/DATABASE_DESIGN.md) and [ER diagrams](../docs/ER_DIAGRAM.md). Creating these files does not create a database on the user's Windows machine; follow the setup guide locally.
