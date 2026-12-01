# ElectroMart

**Supplier directory milestone:** Admin/Manager can register, search, edit and deactivate distributor/wholesaler contacts with optional GSTIN and audit; supplier purchases/payables are still pending. See [SUPPLIERS.md](docs/SUPPLIERS.md).

**New stock milestone:** physical count and movement records are implemented separately from purchasing, billing and costing. See [Inventory](docs/INVENTORY.md).

Electrical Shop Management System using Java, Spring Boot, Angular and MySQL for products, inventory, billing, customers, suppliers and sales.

## E-commerce expansion — Phase 2 backend (feature branch)

An additive, **review-stage** storefront foundation lives in [STOREFRONT.md](docs/STOREFRONT.md). Flyway V7 adds opt-in public product listings and image metadata; Admin/Manager may create/version/publish listings, while guests can read published active products, categories and current retail prices through exact GET routes. No customer registration, public Angular shopping pages, image upload/serving, cart, orders, checkout or payments are implemented yet. **Do not deploy or merge before CI verification.**

## Current implementation

The **authentication, product catalogue, and pricing/barcode milestones** are available in [backend](backend/README.md) and [frontend](frontend/README.md): Java 21, Spring Boot 4.2.0, MySQL/Flyway, local first-Admin provisioning, CSRF-protected login/refresh/logout, RS256 JWTs, current-session authorization, logout-all and password change. Angular 21 and Angular Material provide login, an account workspace, password change and catalogue screens. Admin/Manager can create, edit and deactivate products, categories, brands, units and tax rates; Cashier can read the active catalogue, current selling prices and active barcode identifiers. Admin/Manager can set retail/wholesale prices with a reason, inspect revision history, and assign/generate/deactivate barcodes. See [implemented authentication](docs/AUTHENTICATION.md) and [catalogue behavior](docs/CATALOGUE.md) for exact code and request flows; [pricing and barcodes](docs/PRICING_AND_BARCODES.md) describes the new selling-details screens.

Flyway V1/V2 contain nine identity/session/audit tables, three roles and explicit permission seeds. V3 adds six catalogue tables and a dedicated write-coordination row/table, with PCS, MTR and BOX unit seeds. Migrations contain no default credentials, shop records, products or assumed tax rates; the locked local maintenance command creates the first Admin and shop. V4 adds append-only price revisions and globally unique barcode allocations, with no default price or barcode. Extra unit conversions, inventory, billing, barcode label printing and reporting remain unavailable. Approved design documents describe the target system; a design entry is not an implemented endpoint.

## Run locally on Windows

Follow [the development setup guide](docs/DEVELOPMENT_SETUP.md) to prepare `electromart_db`, create separate local application/migration accounts and start the server with masked password prompts. It uses the existing Java 21, Maven 3.9.10 and MySQL 8.0.40 installation.

If authentication already works, follow the [pricing upgrade steps](docs/DEVELOPMENT_SETUP.md#continue-after-the-catalogue-is-already-working): pull the update, apply V4 with `start-local.ps1 -Mode migrate`, grant the two pricing/barcode table permissions, then restart the backend with `-BrowserOrigin 'http://localhost:4200'` and the Angular client. Open `http://localhost:4200`, use the existing application Admin credentials and choose **Open catalogue**. The existing Node.js 24.11.0/npm 11.6.1 setup is supported; no second Admin bootstrap is needed.

From `backend`, `mvn clean verify` builds the application and runs password, JWT, web-security, catalogue/trade validation and signing-key tests. The optional `mysql-it` profile uses an explicitly configured disposable `electromart_test` database; Backend CI runs authentication, catalogue and trade integrity/concurrency tests against MySQL 8.0.40 and checks key generation/PowerShell syntax on Windows. The integration configuration guard refuses the development database.

From `frontend`, `npm test` runs the client unit tests and `npm run build` creates the production assets. Frontend CI also runs browser error-path tests and a separate browser smoke test against the real Spring/MySQL stack. See the frontend guide for the distinction between fixture tests, real integration evidence and remaining deployment work.

## Documentation

| Document | Purpose |
|---|---|
| [SRS](docs/SRS.md) | Business requirements and scope |
| [HLD](docs/HLD.md) / [LLD](docs/LLD.md) | Architecture and feature design |
| [Database design](docs/DATABASE_DESIGN.md) / [ER diagram](docs/ER_DIAGRAM.md) | Logical business schema and implemented identity/catalogue/trade relationships |
| [API design](docs/API_DESIGN.md) / [OpenAPI](docs/openapi.yaml) | 39 implemented auth/catalogue/trade operations; 64 draft operations remain denied |
| [Catalogue](docs/CATALOGUE.md) | Implemented fields, permissions, versioned edits, invariants and remaining product work |
| [Pricing and barcodes](docs/PRICING_AND_BARCODES.md) | Selling prices, revision history, barcode lifecycle, exact lookup and upgrade steps |
| [Security design](docs/SECURITY_DESIGN.md) / [RBAC matrix](docs/RBAC_MATRIX.md) | Target authentication, session and permission policy |
| [Implemented authentication](docs/AUTHENTICATION.md) | Actual components, routes, credentials, token flow and remaining work |
| [Security checklist](docs/SECURITY_CHECKLIST.md) | Acceptance evidence for the complete security implementation |
| [Development setup](docs/DEVELOPMENT_SETUP.md) | Windows commands, configuration and troubleshooting |

Flyway files in `backend/src/main/resources/db/migration` own schema changes. [database](database/README.md) contains operational setup guidance. Keep credentials outside Git and preserve applied migration history.
