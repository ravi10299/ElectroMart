# ElectroMart Database Design v1.0
References: [SRS](SRS.md), [HLD](HLD.md), [LLD](LLD.md).

Implementation status: [Flyway V1](../backend/src/main/resources/db/migration/V1__identity_foundation.sql) implements nine identity/session/audit tables, including `auth_sessions`. [V2](../backend/src/main/resources/db/migration/V2__seed_builtin_permissions.sql) seeds three roles and 51 permissions without credentials or shop data. [Authentication services](AUTHENTICATION.md) now use these unchanged migrations for transactional login/rotation/revocation. The 41-table dictionary below remains the earlier logical business baseline; authoritative fields/constraints are in the migrations. [V3](../backend/src/main/resources/db/migration/V3__catalogue_metadata.sql) now implements six catalogue tables plus the dedicated singleton catalog_write_lock (16 tables in total before Flyway history). The product base unit is created automatically with factor 1; other conversions, prices, barcodes and transactional tables remain pending. V3 uses version columns for stale-edit detection, foreign keys and checks, and actor metadata for auditable writes. See [catalogue behavior](CATALOGUE.md) and [local setup](DEVELOPMENT_SETUP.md).

## Conventions
MySQL InnoDB, electromart_db, utf8mb4, UTC, 3NF with controlled snapshots and balance caches. Every table has id BIGINT AUTO_INCREMENT PRIMARY KEY. FK means BIGINT foreign key; UQ means unique constraint; M = DECIMAL(19,4), Q = DECIMAL(19,6). Fields are NOT NULL unless marked NULL. Add created_at and updated_at DATETIME(6), created_by and updated_by nullable FK users to mutable business records where applicable; append-only ledgers omit update fields. Index all foreign keys unless covered by a leading composite index. Avoid duplicate indexes. Default FK deletion RESTRICT; no cascade deletion of posted history. Explicit defaults, check constraints and migration order will be implemented and tested in Flyway.

## Table dictionary (41 tables)
| Table | Columns besides id and common audit fields | Additional index candidates |
|---|---|---|
| users | username VARCHAR(100) UQ; password_hash VARCHAR(255); display_name VARCHAR(150); active BOOLEAN; version BIGINT | username |
| roles | code VARCHAR(50) UQ; name VARCHAR(100) | code |
| permissions | code VARCHAR(100) UQ; description VARCHAR(255) | code |
| user_roles | user_id FK users; role_id FK roles; UQ(user_id,role_id) | role_id |
| role_permissions | role_id FK roles; permission_id FK permissions; UQ(role_id,permission_id) | permission_id |
| refresh_tokens | user_id FK users; token_hash BINARY(32) UQ; family_id CHAR(36); expires_at DATETIME(6); revoked_at DATETIME(6) NULL; replaced_by_id FK refresh_tokens NULL | user_id, family_id |
| shops | code VARCHAR(50) UQ; name VARCHAR(150); gstin VARCHAR(15) NULL; address TEXT; timezone VARCHAR(64) | code |
| categories | name VARCHAR(150) UQ; active BOOLEAN | name |
| brands | name VARCHAR(150) UQ; active BOOLEAN | name |
| units | code VARCHAR(30) UQ; name VARCHAR(100); fractional BOOLEAN | code |
| products | sku VARCHAR(80) UQ; name VARCHAR(200); category_id FK categories; brand_id FK brands NULL; base_unit_id FK units; tax_rate_id FK tax_rates; hsn VARCHAR(20); warranty_months INT; active BOOLEAN; version BIGINT | name, category_id, brand_id |
| product_units | product_id FK products; unit_id FK units; factor Q; UQ(product_id,unit_id) | unit_id |
| product_barcodes | product_unit_id FK product_units; barcode VARCHAR(100) UQ | product_unit_id |
| product_prices | shop_id FK shops; product_unit_id FK product_units; price_type VARCHAR(20); amount M; UQ(shop_id,product_unit_id,price_type) | product_unit_id |
| tax_rates | code VARCHAR(50); rate DECIMAL(7,4); effective_from DATE; effective_to DATE NULL; UQ(code,effective_from) | effective_from |
| stock_balances | shop_id FK shops; product_id FK products; quantity Q; average_cost M; version BIGINT; UQ(shop_id,product_id) | product_id |
| stock_movements | shop_id FK shops; product_id FK products; quantity_delta Q; unit_cost M; value_delta M; purchase_item_id FK purchase_items NULL; sale_item_id FK sale_items NULL; purchase_return_item_id FK purchase_return_items NULL; sale_return_item_id FK sale_return_items NULL; adjustment_item_id FK stock_adjustment_items NULL; occurred_at DATETIME(6) | (shop_id,product_id,occurred_at) |
| stock_adjustments | shop_id FK shops; reason VARCHAR(255); status VARCHAR(20); posted_at DATETIME(6) NULL | (shop_id,status) |
| stock_adjustment_items | adjustment_id FK stock_adjustments; product_id FK products; quantity_delta Q; unit_cost M | adjustment_id |
| suppliers | name VARCHAR(200); phone VARCHAR(30) NULL; gstin VARCHAR(15) NULL; address TEXT NULL; active BOOLEAN | name, gstin |
| purchases | shop_id FK shops; supplier_id FK suppliers; supplier_invoice VARCHAR(100); invoice_date DATE; status VARCHAR(20); subtotal M; tax M; total M; posted_at DATETIME(6) NULL; UQ(shop_id,supplier_id,supplier_invoice) | (shop_id,invoice_date) |
| purchase_items | purchase_id FK purchases; product_id FK products; unit_id FK units; quantity Q; factor Q; unit_price M; discount M; taxable M; tax_rate DECIMAL(7,4); cgst M; sgst M; igst M; total M; hsn VARCHAR(20) | purchase_id, product_id |
| purchase_returns | purchase_id FK purchases; return_number VARCHAR(100) UQ; status VARCHAR(20); total M; posted_at DATETIME(6) NULL | purchase_id |
| purchase_return_items | return_id FK purchase_returns; purchase_item_id FK purchase_items; quantity Q; base_quantity Q; credit M; tax M; inventory_value M | return_id, purchase_item_id |
| customers | name VARCHAR(200); phone VARCHAR(30) NULL; gstin VARCHAR(15) NULL; address TEXT NULL; active BOOLEAN | name, phone |
| sales | shop_id FK shops; customer_id FK customers NULL; invoice_number VARCHAR(100) NULL; financial_year VARCHAR(9); business_date DATE; status VARCHAR(20); billing_type VARCHAR(20); price_type VARCHAR(20); place_of_supply VARCHAR(50); subtotal M; discount M; tax M; rounding M; total M; posted_at DATETIME(6) NULL; UQ(shop_id,financial_year,invoice_number) | (shop_id,business_date), customer_id |
| sale_items | sale_id FK sales; product_id FK products; unit_id FK units; product_name VARCHAR(200); quantity Q; factor Q; unit_price M; discount M; taxable M; tax_rate DECIMAL(7,4); cgst M; sgst M; igst M; total M; unit_cost M; hsn VARCHAR(20) | sale_id, product_id |
| sale_returns | sale_id FK sales; return_number VARCHAR(100) UQ; status VARCHAR(20); total M; posted_at DATETIME(6) NULL | sale_id |
| sale_return_items | return_id FK sale_returns; sale_item_id FK sale_items; quantity Q; base_quantity Q; credit M; tax M; disposition VARCHAR(20); inventory_value M | return_id, sale_item_id |
| payment_methods | code VARCHAR(30) UQ; name VARCHAR(100); active BOOLEAN | code |
| payments | shop_id FK shops; method_id FK payment_methods; customer_id FK customers NULL; supplier_id FK suppliers NULL; direction VARCHAR(20); amount M; reference VARCHAR(150) NULL; reversal_of_id FK payments NULL; occurred_at DATETIME(6) | (shop_id,occurred_at), customer_id, supplier_id |
| payment_allocations | payment_id FK payments; sale_id FK sales NULL; purchase_id FK purchases NULL; sale_return_id FK sale_returns NULL; purchase_return_id FK purchase_returns NULL; amount M | payment_id, sale_id, purchase_id, sale_return_id, purchase_return_id |
| expense_categories | name VARCHAR(100) UQ; active BOOLEAN | name |
| expenses | shop_id FK shops; category_id FK expense_categories; method_id FK payment_methods; amount M; business_date DATE; description VARCHAR(255); status VARCHAR(20); reversal_of_id FK expenses NULL | (shop_id,business_date), category_id |
| warranties | sale_item_id FK sale_items; serial_number VARCHAR(100) NULL; starts_on DATE; ends_on DATE; terms TEXT | sale_item_id, serial_number |
| warranty_claims | warranty_id FK warranties; claimed_at DATETIME(6); status VARCHAR(30); description TEXT; resolution TEXT NULL | warranty_id, status |
| invoice_sequences | shop_id FK shops; financial_year VARCHAR(9); document_type VARCHAR(30); next_number BIGINT; UQ(shop_id,financial_year,document_type) | shop_id |
| shop_settings | shop_id FK shops; setting_key VARCHAR(100); setting_value JSON; UQ(shop_id,setting_key) | shop_id |
| audit_logs | shop_id FK shops NULL; actor_id FK users NULL; action VARCHAR(100); entity_type VARCHAR(80); entity_id BIGINT NULL; details JSON; occurred_at DATETIME(6) | (shop_id,occurred_at), actor_id, (entity_type,entity_id) |
| idempotency_keys | shop_id FK shops; operation VARCHAR(80); request_key VARCHAR(100); request_hash BINARY(32); result_id BIGINT; created_at DATETIME(6); UQ(shop_id,operation,request_key) | created_at |
| backup_history | shop_id FK shops; started_at DATETIME(6); completed_at DATETIME(6) NULL; status VARCHAR(20); object_ref VARCHAR(255) NULL; checksum VARCHAR(128) NULL; error_summary VARCHAR(255) NULL | (shop_id,started_at) |

## Integrity and posting rules
- Positive unit factors, quantities and payment amounts; nonnegative prices and balances; signed nonzero stock movement quantities. Tax rates 0–100. Validate enum values with checks. Base unit conversion equals one. Enforce one movement source per row and exactly one allocation target per row using CHECK constraints; validate cross-document ownership and shop consistency in transactional services. Payment customer/supplier must match target; anonymous cash sales may have neither. Credit is not a payment method. Returns and reversals use signed effects with explicit direction, not destructive updates.
- Lock stock balances in stable product order, invoice sequence rows and affected original documents; validate stock and remaining return quantities under lock. Post documents, movements, payments, allocations and audit atomically. Use unique idempotency scope and request fingerprint; replay same request, reject mismatched payload. Draft invoice number may be null; posted invoices must have a number. No negative stock.
- Moving weighted average: receipt average = (old stock value + receipt inventory cost)/(old quantity + received quantity); issues use current average, snapshot cost on sale line. Sellable sales returns restore original issue cost and recalculate average; purchase returns reduce inventory using current carrying cost, with difference from supplier credit tracked as a costing variance (accounting policy to validate). Damaged returns do not increase sellable stock. Reconcile movement values and balances; reset residual value when quantity reaches zero using controlled rounding adjustment. Cost excludes recoverable GST; treatment of freight and nonrecoverable tax needs accountant approval.
- Compute taxes with BigDecimal, store historical HSN/rate/component amounts, unit conversion and prices. Proposed invoice currency INR, final payable rounded to two decimals with explicit rounding difference; exact GST rounding, credit-note format, invoice series and financial-year rules require accountant validation. Snapshot seller/buyer identity and address on posted documents: add JSON invoice_snapshot to sales and purchases during migration design. Return tax components should be preserved in snapshot or explicit columns in migration design.
- Outstanding balances derive from posted invoices minus valid credits and allocated net payments; prevent over-allocation and cross-party allocations. Refunds link to return documents. Expense reversal and payment reversal preserve original entries. Reports are operational, not a statutory general ledger.
- Passwords BCrypt; refresh tokens store only cryptographic hash, rotate and revoke families. Audit details exclude secrets. Backups encrypted; object references never contain credentials.
- Future branch scope uses shop_id on transactional records. Fully disconnected client synchronization requires additional tables and conflict policy; not included in 41-table baseline. Warranty serial tracking granularity and damaged stock tracking need detailed validation.

## Migration and verification
Create identity/master tables before dependent transactional tables; add circular/self-reference constraints after creation where necessary. Seed roles, permissions, units and payment methods without passwords. Test migrations against clean MySQL, FK/check enforcement, rollback, concurrent last-unit sales, idempotency, payment reconciliation and backup restore. This is a logical schema, not executable DDL; final nullability, indexes, defaults, snapshots and constraints must be verified in migrations.
