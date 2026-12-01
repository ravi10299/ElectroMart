# ElectroMart — High-Level Design
Version 1.0 | Approved architecture baseline
Reference: [SRS](SRS.md)

## 1. Architecture
Modular monolith with Angular frontend, Spring Boot REST backend and a single MySQL database per initial shop deployment. Modules have explicit interfaces and own their business logic; no microservices initially.

```mermaid
flowchart TD
  U[Admin / Manager / Cashier] --> A[Angular POS and administration]
  A -->|HTTPS REST /api/v1| S[Spring Security]
  S --> C[Spring Boot feature controllers]
  C --> B[Application and domain services]
  B --> R[Spring Data JPA repositories]
  R --> M[(MySQL)]
  B --> O[Audit and backup coordination]
  M --> E[Encrypted backup process]
  E -->|When internet available| Q[Cloud backup storage]
```

## 2. Technology decisions
Angular, Angular Material, SCSS; Java, Spring Boot, Spring Security, Spring Data JPA/Hibernate; MySQL, Flyway, Maven; OpenAPI; JUnit, Mockito, Testcontainers; SLF4J/Logback; Docker and GitHub. Select mutually compatible supported versions during setup. Docker Compose is proposed for local development and deployment; validate Windows hardware and operational requirements.

## 3. Module boundaries
| Module | Responsibility |
|---|---|
| Authentication | Identity, sessions, roles and access checks |
| Dashboard | Authorized read-only operational summaries |
| Products | SKU, pricing, units, barcode and warranty terms |
| Categories | Product classification |
| Brands | Brand catalog |
| Inventory | Stock ledger, balances and adjustments |
| Suppliers | Supplier master and payable views |
| Purchases | Procurement posting and stock receipts |
| Customers | Customer master and receivable views |
| Billing/POS | Invoice preparation, posting and print views |
| Sales | Sales history and invoice queries |
| Payments | Receipts, disbursements and allocations |
| Returns | Return eligibility, credits and stock disposition |
| Expenses | Expense records |
| Reports | Read models and reconciled summaries |
| Settings | Shop, tax, language and printer configuration |
| Audit | Append-oriented security and business activity history |

Warranty claims belong to the product/sales domain. Shared infrastructure covers validation, error handling, security, localization and persistence. Avoid circular module dependencies; coordinate cross-module workflows through application services.

## 4. Repository layout
```text
ElectroMart/
  backend/
  frontend/
  database/
  docs/
    SRS.md
    HLD.md
    LLD.md
    DATABASE_DESIGN.md
    API_DESIGN.md
    SECURITY_DESIGN.md
  docker-compose.yml
  .gitignore
  README.md
```
The backend foundation, [authentication backend](AUTHENTICATION.md) and [Angular authentication client](../frontend/README.md) are implemented; see [development setup](DEVELOPMENT_SETUP.md). [Catalogue metadata](CATALOGUE.md) is also implemented: five resources, role-limited writes, active-only Cashier reads, versioned edits and atomic audit. [Base-unit prices and barcodes](PRICING_AND_BARCODES.md) are implemented through append-only price revisions, product-version preconditions, barcode soft deactivation and exact active lookup. Physical-count inventory is now implemented as the first stock slice in [INVENTORY.md](INVENTORY.md). Supplier directory and **goods receipt stock posting** are implemented in [SUPPLIERS_AND_RECEIVING.md](SUPPLIERS_AND_RECEIVING.md). Full purchase tax/payment/payable posting, sales, inventory valuation, extra unit conversions and billing remain planned. Backend packages are feature-based, with controller, service, repository, entity and DTO components as needed. Angular uses core and feature areas, shared presentation components and lazy-loaded routes. Flyway migrations in backend resources are the authoritative schema history; database/ may hold operational scripts, not competing schema definitions.

## 5. Request and security flow
Angular sends JSON requests to /api/v1. Spring Security validates identity and authorization before controllers invoke application services. Services validate business rules and coordinate repositories inside appropriate transactions. DTOs isolate persistence entities from API contracts. Central exception handling returns safe structured errors and correlation IDs.

Login verifies an adaptive password hash (BCrypt proposed). Use short-lived JWT access tokens, rotating refresh credentials in secure HttpOnly cookies, server-side refresh session tracking and revocation. Keep access tokens in memory, not persistent browser storage. Protect cookie endpoints against CSRF; use HTTPS, restrictive CORS, rate limits and least privilege. Enforce ADMIN, MANAGER and CASHIER permissions server-side. Exact token lifetimes, claims and permission matrix belong in SECURITY_DESIGN.md.

## 6. Transaction and data architecture
MySQL is the authoritative operational store. Use foreign keys, unique constraints, decimal monetary/quantity values, migrations and indexed queries. Posted documents retain historical prices and taxes. Stock movements and payment allocations are traceable. Sale, purchase and return posting coordinate invoice, inventory, payment and audit changes in one database transaction where applicable. Use concurrency controls and idempotency keys to prevent overselling and duplicate posting. External side effects occur after commit with retryable delivery where needed. Costing, tax rounding and invoice numbering policies require detailed design and accountant validation.

## 7. Key workflows
- Purchase: validate supplier invoice, post receipt and payable/payment, update stock.
- Sale: scan/search, validate pricing and stock, calculate applicable taxes on server, post invoice and payment/receivable, print committed invoice.
- Return: validate original line and remaining quantity, authorize, post credit/refund and stock disposition.
- Payment: allocate receipt or disbursement to outstanding documents, reconcile balances.
- Reporting: query authorized posted records; reconcile stock and financial totals.

## 8. Local and cloud deployment
Initial deployment uses a shop-local Spring Boot server and MySQL, with Angular served through the same origin or a local reverse proxy. POS clients access the local server over the shop network. Internet outage does not prevent local billing if the server and LAN remain healthy. Cloud backup jobs retry when connectivity returns; encrypted backups use restricted credentials and tested restoration. Cloud backup is not live multi-device database synchronization. Do not expose MySQL directly to the internet.

Local server or LAN failure prevents ordinary browser POS operation. Fully disconnected client support and cloud-hosted operational access remain separate design work required to satisfy the full SRS online/offline scope. Define durable local queues, conflict handling, invoice numbering, offline authorization and reconciliation before enabling such workflows. No automatic bidirectional replication is assumed. Future multi-branch design must establish authoritative ownership and synchronization rules.

## 9. Reliability and operations
Use health checks, structured logs without secrets, correlation IDs, backup monitoring, disk-space alerts and controlled migrations. Separate development, test and production settings. Secrets supplied outside Git. Daily encrypted backup and proposed RPO 24h/RTO 4h from SRS require validation; test restore regularly. Document local startup, recovery and upgrades. Validate printers, barcode scanners and power/network resilience at the shop.

## 10. Testing and quality
Unit tests for business calculations, integration tests against MySQL with Testcontainers, API security and transaction tests, Angular component and end-to-end tests, hardware acceptance, offline internet outage and recovery tests, backup restoration and concurrency/idempotency tests. CI should build and test both applications and check migrations before release.

## 11. Open design decisions
Exact framework versions, permission matrix, tax compliance, costing method, printer models, invoice numbering, backup provider, remote access topology, disconnected-client synchronization and performance workload remain open. Proposed implementation details in this HLD must be validated in LLD, database, API and security designs. The initial backend foundation is described in [development setup](DEVELOPMENT_SETUP.md); this architecture document does not establish completion of the remaining application or deployment.
