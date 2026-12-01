# ElectroMart database
MySQL / InnoDB / utf8mb4 / UTC. Database: electromart_db.

Authoritative schema migrations live in backend/src/main/resources/db/migration as versioned Flyway files. This directory contains operational scripts, not a competing schema. Keep applied migrations immutable; configure credentials externally and separate development/test/production identities. Validate upgrades and recovery on disposable MySQL before production.

## V6 supplier and goods receipt upgrade

Flyway V6 adds supplier masters and immutable goods receipt headers/lines, extending the V5 stock movement ledger with nullable `receipt_line_id` and exactly-one-source CHECK. Existing V1–V5 records are preserved. After Flyway migrates, execute `source database/enable-suppliers-purchases-local.sql;` in MySQL as root from the repository root. It grants supplier INSERT/UPDATE and receipt/line INSERT-only; stock receiving also needs existing V5 balance/movement grants. No default supplier, shop product, tax rate, invoice, payable or stock receipt is seeded. See [receiving design](../docs/SUPPLIERS_AND_RECEIVING.md).

## V5 stock counts

Flyway V5 adds `stock_balances`, `stock_adjustments` and `stock_movements`. After migration, execute `source database/enable-inventory-local.sql;` from MySQL as local root (in repository root). It allows INSERT/UPDATE balances and INSERT-only count/movement history for runtime. No seed balances, direct sales, purchases or cost postings are included. See [inventory documentation](../docs/INVENTORY.md).

## Implemented migrations

`V1__identity_foundation.sql` creates nine identity/session/audit tables; `V2__seed_builtin_permissions.sql` seeds three roles and their explicit permissions. V3 adds categories, brands, units, tax_rates, products and product_units, plus the constant-row catalog_write_lock table. PCS/MTR/BOX are seeded as units; no conversion between them is assumed. No staff account, password, shop, product or tax rate is seeded. Transactional authentication services implement login lockout, session rotation and revocation. Catalogue/trade mutations and audit history commit together; coherent trade reads take a shared coordination lock while mutations take the exclusive lock. V4 adds `product_prices` as immutable retail/wholesale revision snapshots and `product_barcodes` as permanently unique allocations with soft deactivation: 18 application/infrastructure tables before Flyway history. Additional conversions and transactional business tables remain pending. Applied V1–V3 were not edited.

For a new Windows installation, [setup-local.sql](setup-local.sql) creates `electromart_db` and separate local application/migration accounts, prints newly generated passwords locally, and preserves existing data/passwords. After the non-web migration command creates the tables, [enable-auth-local.sql](enable-auth-local.sql) adds runtime UPDATE on users, INSERT/UPDATE on sessions/refresh tokens and INSERT on audit logs. After V3 exists, [enable-catalog-local.sql](enable-catalog-local.sql) adds INSERT/UPDATE on five catalogue masters, INSERT on product_units and UPDATE on the dedicated constant coordination table. The last grant permits MySQL locking reads without granting shop updates. After V4 exists, [enable-pricing-local.sql](enable-pricing-local.sql) grants INSERT on price revisions and INSERT/UPDATE on barcode allocations. Existing catalogue installations need only V4 and that pricing grant script. Price UPDATE/DELETE and barcode DELETE remain unavailable. Runtime user/role/shop creation, DDL and audit UPDATE/DELETE remain unavailable. First Admin provisioning uses the migration identity in a local command. Follow [development setup](../docs/DEVELOPMENT_SETUP.md) for ordering.

The startup migration credentials are a local-development convenience. Before production, separate migration execution from the runtime process and provision its narrower credentials, TLS and security implementation.

See [database design](../docs/DATABASE_DESIGN.md) and [ER diagrams](../docs/ER_DIAGRAM.md). Creating these files does not create a database on the user's Windows machine; follow the setup guide locally.
