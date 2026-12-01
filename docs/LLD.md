# ElectroMart — Low-Level Design
Version 1.0 | Approved structural baseline
References: [SRS](SRS.md), [HLD](HLD.md)

## 1. Backend structure
Maven group com.electromart, artifact electromart, Java base package com.electromart. Use feature packages under modules: auth, user, dashboard, product, category, brand, inventory, supplier, purchase, customer, billing, sales, payment, returns, expense, warranty, report, settings, audit. Shared packages: config, security, common, exception. Each feature contains controller, service, repository, entity, dto, mapper and enums as needed. ElectroMartApplication resides at the root. Resources contain application.yml, application-dev.yml, application-prod.yml and db/migration. Tests mirror feature packages. Secrets are external to Git.

## 2. Layer contracts
Controllers validate request DTOs and delegate to services; services enforce authorization and business invariants, coordinate transactions and return response DTOs; repositories encapsulate persistence; mappers convert entities and DTOs. Do not serialize JPA entities directly. Cross-feature operations call service interfaces rather than accessing another module's repository. Use constructor injection. Apply strategy, factory, builder and observer patterns only when justified; events for external effects run after commit, with durable delivery where required.

## 3. Feature class and operation design
| Feature | Principal classes | Service operations |
|---|---|---|
| Auth/user | AuthController, AuthService, UserService, UserRepository, RefreshSessionRepository | login, refresh, logout, deactivate, assignRole |
| Dashboard | DashboardController, DashboardService | summarize authorized metrics |
| Product | ProductController, ProductService, ProductRepository, ProductMapper | create, update, search, deactivate, assignBarcode |
| Category/brand | CategoryService, BrandService, corresponding controllers/repositories | create, update, list, deactivate |
| Inventory | InventoryService, StockMovementRepository, StockBalanceRepository | receive, issue, adjust, getBalance |
| Supplier/customer | SupplierService, CustomerService, corresponding repositories/controllers | create, update, search, balance |
| Purchase | PurchaseController, PurchaseService, PurchaseRepository | draft, post, get |
| Billing/sales | BillingController, BillingService, SalesService, SaleRepository | quote, post, search, getInvoice |
| Payment | PaymentController, PaymentService, PaymentRepository | collect, disburse, allocate, reverse |
| Returns | ReturnController, ReturnService, ReturnRepository | validate, post, get |
| Expense | ExpenseController, ExpenseService, ExpenseRepository | record, search, reverse |
| Warranty | WarrantyController, WarrantyService, WarrantyRepository | register, checkEligibility, recordClaim |
| Reports | ReportController, ReportService | sales, purchases, stock, balances, profit |
| Settings | SettingsController, SettingsService | read, update authorized settings |
| Audit | AuditService, AuditRepository, AuditController | append, search authorized events |

The business class names and signatures below are design proposals. Concrete implemented authentication classes and their request flow are documented in [AUTHENTICATION.md](AUTHENTICATION.md).

## 4. Common contracts
Use BIGINT identifiers, BigDecimal for money and quantities, snake_case database names, camelCase Java fields and PascalCase classes. Database electromart_db. Store instants in UTC; display Asia/Kolkata and derive business dates in shop timezone. API prefix /api/v1. Use Bean Validation, global exception handling, structured error responses with code, message, field errors and correlation ID. Use pagination with bounded page sizes. Return 400 for invalid input, 401 for missing/invalid authentication, 403 for forbidden access, 404 for missing resources and 409 for conflicts. Final endpoint contracts belong in API_DESIGN.md.

## 5. Product and inventory
Current implementation separates [catalogue metadata](CATALOGUE.md) from [base-unit prices/barcodes](PRICING_AND_BARCODES.md). V4 uses immutable retail/wholesale price snapshots with explicit tax basis and a reason, and permanently unique barcode allocations. Product-version If-Match coordinates metadata and trade edits; shared/exclusive catalogue locks keep reads coherent and audit atomic. The broader target flow below also includes conversions and stock that remain unimplemented.

ProductRequest carries SKU, name, category, brand, HSN, tax configuration, prices, base unit, conversions, warranty and optional barcode. ProductService validates uniqueness and positive conversion factors, maps DTO and persists. Generate unique barcode identifiers when requested; scanner input resolves a barcode to product and unit. Deactivate referenced products rather than deleting. InventoryService converts quantities to base units, locks affected balance rows in stable order, validates available stock, writes immutable movement records and updates balances in the same transaction. Adjustments require reason and authorization. Reconcile balance against movement ledger. Precision and costing policy remain database design decisions.

## 6. Purchase posting
PurchaseService loads draft, checks supplier, line quantities, costs, taxes and duplicate supplier invoice policy. In a transaction, lock draft, calculate authoritative totals, record historical line values, receive inventory, record payable/payment allocations and audit, mark posted. Roll back all changes on failure. Repeated posting returns existing result for the same idempotency key and payload; conflicting reuse returns 409.

## 7. Billing and sales posting
BillingService.quote calculates provisional totals; posting recalculates from authoritative prices, approved discounts, unit conversions and applicable taxes. Validate customer for credit, stock availability, payment allocation and permissions. Within one transaction, lock stock rows, allocate unique invoice number, persist sale and lines, issue stock, record payments/receivable and audit. Print only after commit; reprints use stored invoice snapshot. Sale states DRAFT, POSTED and REVERSED are proposed; payment status is separate (UNPAID, PARTIAL, PAID). Do not silently edit posted invoices. Invoice numbering and statutory tax rules require accountant validation.

## 8. Payments, returns and warranty
PaymentService validates positive amounts and eligible outstanding documents, locks affected balances, persists payment and allocations, prevents over-allocation and records reversals rather than deleting posted records. Support cash, UPI, card and credit/partial/split settlement; credit is outstanding liability, not a cash receipt. ReturnService locks original invoice lines, checks remaining returnable quantity and permissions, computes credit from historical line values, posts refund/credit and stock disposition atomically. Damaged returns are not sellable stock. WarrantyService records applicable terms at sale and links claims to original sale line, serial number where relevant, and claim history.

## 9. Concurrency and idempotency
Use database transactions, unique constraints, row-level locking for stock and invoice sequences, and optimistic versioning for editable master data where appropriate. Persist idempotency key, operation scope, request fingerprint and result reference atomically with posting. Handle deadlocks with bounded retries only for safe idempotent operations. Test simultaneous sales of the last unit and duplicate payment submissions. Exact isolation and locking strategy must be validated against MySQL.

## 10. Authentication and authorization
AuthService verifies adaptive password hashes, issues short-lived JWT access tokens and rotating refresh credentials. Refresh sessions are tracked server-side with revocation and reuse detection. Browser access tokens remain in memory; refresh cookie is HttpOnly, Secure in HTTPS deployment, with appropriate SameSite and CSRF protection. Spring Security validates access tokens and enforces role and operation permissions. Deactivation and role changes revoke refresh sessions; define access-token invalidation policy in SECURITY_DESIGN.md. Never log passwords or tokens. Bootstrap admin securely without hardcoded credentials.

## 11. Angular structure
src/app/core contains guards, interceptors, services and models; shared contains components, directives, pipes and validators; layouts contains auth-layout and main-layout; features contains auth, dashboard, products, categories, brands, inventory, purchases, billing, sales, customers, suppliers, payments, returns, expenses, warranty, reports, settings, audit and user administration. Use app.config.ts, app.routes.ts, assets and environments. Prefer standalone components, lazy routes, reactive forms, Angular Material and SCSS. Feature services call typed REST APIs. Guards improve navigation but do not replace server authorization. Interceptor attaches access token to trusted API requests, coordinates a single refresh in flight and retries eligible requests once; never recursively refresh login/refresh failures. Show clear loading, validation and connectivity states. Hindi/English localization and print layouts require acceptance tests.

## 12. Audit, reports and settings
AuditService records actor, action, entity, timestamp and sanitized change details for sensitive operations. Transactional business audit entries commit with the business operation. Authentication failures use separate security logging. Reports query posted records, exclude or account for reversals, apply role-based cost visibility and reconcile to stock and payment ledgers. Settings changes are authorized and audited; historical invoice values remain unchanged.

## 13. Offline and backup
Initial POS uses shop-local server and MySQL over LAN; internet loss does not interrupt local operations. Encrypted cloud backup retries when connectivity returns; restore is tested. Local server outage is not covered by this initial design. Fully disconnected client queue, conflict resolution, remote operational access and offline authorization require separate design before implementation. Do not treat backup as live synchronization.

## 14. Test design
Unit tests cover conversion, tax/discount, return eligibility, allocation and permission rules. MySQL integration tests verify rollback, uniqueness, locking and migration behavior. API tests cover authorization, validation and idempotency. Angular tests cover forms, token refresh, routing and POS. End-to-end tests cover purchase-to-sale, credit collection, returns, warranty, bilingual UI, printing and internet outage. Hardware and backup restore acceptance are mandatory before production.

## 15. Remaining decisions
Database schema, decimal precision, costing, tax rounding, invoice sequences, detailed permissions, token lifetimes, API contracts, printer hardware, supported framework versions and disconnected-client design remain open. Resolve these in DATABASE_DESIGN.md, API_DESIGN.md and SECURITY_DESIGN.md or dedicated architecture decisions. See [development setup](DEVELOPMENT_SETUP.md) for the initial backend foundation. [Authentication](AUTHENTICATION.md) and [catalogue metadata](CATALOGUE.md) now have concrete implementations. The other feature-class and workflow designs above remain implementation targets; stock, pricing, barcode and billing behavior is not supplied by the catalogue milestone.
