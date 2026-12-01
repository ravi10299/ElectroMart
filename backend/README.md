# ElectroMart backend

Supplier directory V6 adds five Admin/Manager-only supplier routes (list/detail/create/edit/deactivate) with shop scope, version checks and atomic audit. Purchase posting and supplier payables remain pending; see [SUPPLIERS](../docs/SUPPLIERS.md).

Inventory V5 supports stock balance reads, movement history and idempotent physical-count posting, with server-side roles and audit. Purchases, sales and valuation remain unimplemented; see [Inventory](../docs/INVENTORY.md).

Java 21 / Spring Boot 4.2.0 / Maven / MySQL / Flyway. Maven coordinates: `com.electromart:electromart:0.1.0-SNAPSHOT`; application package: `com.electromart`.

Follow the complete [Windows development setup](../docs/DEVELOPMENT_SETUP.md) for the existing Java 21, Maven 3.9.10 and MySQL 8.0.40 installation. It covers database preparation, separate runtime/migration accounts, masked credential entry, startup, health verification and troubleshooting. Connector/J 9.7.0 is selected for that MySQL server; other versions follow the Spring Boot parent.

## Run from this directory

After preparing the database and accounts as described in the guide:

```powershell
mvn clean verify
```

```powershell
.\scripts\start-local.ps1
```

The first command runs the normal build and password/JWT/web/key/catalogue/trade-validation tests without requiring MySQL. Before the first authenticated startup, follow the setup guide to migrate V1–V4, grant narrow runtime authentication/catalogue/trade writes and run `.\scripts\bootstrap-admin.ps1`. Existing catalogue installations use the pricing upgrade section and keep their Admin. The start launcher prompts for the two existing database passwords, provisions/preserves an external signing key, supplies temporary loopback-development configuration and starts the backend. Stop it with Ctrl+C.

From another PowerShell window:

```powershell
Invoke-RestMethod -Uri 'http://localhost:8080/actuator/health'
```

Successful local startup returns `status: UP`. The server binds to `127.0.0.1:8080`. Seven auth routes implement CSRF bootstrap, login, refresh, logout, me, logout-all and password change. Run `.\scripts\test-auth-local.ps1` in the second window to verify the complete login/refresh/logout cycle without printing tokens. The 25 catalogue routes add list/detail/create/update/deactivate for products, categories, brands, units and tax rates; see [CATALOGUE.md](../docs/CATALOGUE.md). Seven pricing/barcode routes add selling details, revision history, barcode lifecycle and exact lookup; see [PRICING_AND_BARCODES.md](../docs/PRICING_AND_BARCODES.md). All 64 remaining unimplemented routes remain denied, including for Admin. There is no default application password.

## Database and implementation boundaries

Versioned migrations in `src/main/resources/db/migration` are authoritative. V1/V2 create the identity/session tables and role/permission seeds. V3 adds catalogue metadata, a constant write-coordination row and PCS/MTR/BOX units without inserting staff passwords, shop records, products or assumed tax rates. V4 adds immutable selling-price revisions and unique barcode allocations. Hibernate validates the schema. Keep existing applied migrations immutable and add new versions for subsequent changes.

The optional `mysql-it` Maven profile requires a disposable `electromart_test` database and explicit test credentials; see the setup guide. The [Angular client](../frontend/README.md) now supplies login, account, password-change, catalogue, selling-details and barcode-lookup screens. For its development proxy, start the backend with `./scripts/start-local.ps1 -BrowserOrigin 'http://localhost:4200'`; use the same parameter with `test-auth-local.ps1`. Omitting it preserves the backend-only origin 8080 default. Additional unit conversions, stock, billing, barcode label printing and production/LAN deployment remain subsequent work. Actual authentication is explained in [AUTHENTICATION.md](../docs/AUTHENTICATION.md); the broader target remains in [SECURITY_DESIGN.md](../docs/SECURITY_DESIGN.md), [RBAC_MATRIX.md](../docs/RBAC_MATRIX.md) and [SECURITY_CHECKLIST.md](../docs/SECURITY_CHECKLIST.md).
