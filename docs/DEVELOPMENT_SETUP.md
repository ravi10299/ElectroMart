# ElectroMart local development setup

## Continue after inventory is working

V6 adds a supplier directory and an internal goods-receipt workflow that increases inventory. This is **not** full GST purchase invoicing or payables. Before upgrading, stop the running backend and Angular terminals with **Ctrl+C**. Preserve the existing shop database, first Admin, MySQL passwords and JWT signing keys.

From PowerShell:

```powershell
Set-Location 'C:\Users\raviv\Desktop\ElectroMart\ElectroMart'
git pull --ff-only origin main
git status -sb
Set-Location backend
.\scripts\start-local.ps1 -Mode migrate
```

Enter your previously saved `electromart_app` and `electromart_migrator` passwords at masked prompts. Flyway applies pending **V6** and validates **all six** migration versions before exiting normally with `BUILD SUCCESS`. This does not start an HTTP server, reset the Admin or change any existing receipt/stock data.

Return to repo root and log in to local MySQL as root:

```powershell
Set-Location ..
mysql -u root -p
```

Inside `mysql>`:

```sql
source database/enable-suppliers-purchases-local.sql;
exit
```

This adds only runtime INSERT/UPDATE on suppliers and INSERT on goods receipt headers/lines. The previously applied inventory grants from V5 are also required. **If you skipped V5's local grant script**, after migrating V6 run `source database/enable-inventory-local.sql;` before the V6 grant script (both from the repository root in MySQL). Neither script removes prior data or rotates passwords. Existing V1–V5 migrations and keys must not be edited.

Start backend (keep window open):

```powershell
Set-Location backend
.\scripts\start-local.ps1 -BrowserOrigin 'http://localhost:4200'
```

In a separate PowerShell window:

```powershell
Set-Location 'C:\Users\raviv\Desktop\ElectroMart\ElectroMart\frontend'
npm.cmd start
```

Open `http://localhost:4200`, sign in with existing Admin, choose **Suppliers** and **Receive goods**. Create a supplier, and test a very small **verified physical delivery** in the receiving form before larger entries. The reference cost register is not a GST invoice, payable or payment ledger. Check [supplier and receipt rules](SUPPLIERS_AND_RECEIVING.md). If the backend is unresponsive, `Invoke-RestMethod -Uri 'http://localhost:8080/actuator/health'` should return `UP`.

## Previous milestone: physical stock counts

## Continue after pricing and barcodes are working

Physical stock count inventory V5 adds shop-scoped balances and audited movement history. Stop backend and Angular with **Ctrl+C** before upgrading. Preserve existing Admin, MySQL passwords, catalogue data and signing keys.

```powershell
Set-Location 'C:\Users\raviv\Desktop\ElectroMart\ElectroMart'
git pull --ff-only origin main
git status -sb
Set-Location backend
.\scripts\start-local.ps1 -Mode migrate
```

Enter the saved `electromart_app` and `electromart_migrator` MySQL passwords. Flyway V5 should apply, validate, then exit after `BUILD SUCCESS`. Return to repository root:

```powershell
Set-Location ..
mysql -u root -p
```

At the MySQL prompt, provide MySQL **root** password and execute:

```sql
source database/enable-inventory-local.sql;
exit
```

The three grants allow INSERT/UPDATE stock balances and INSERT-only stock count/movement history. They preserve all existing records. Start backend, keeping window open:

```powershell
Set-Location backend
.\scripts\start-local.ps1 -BrowserOrigin 'http://localhost:4200'
```

Open a second PowerShell window and start Angular:

```powershell
Set-Location 'C:\Users\raviv\Desktop\ElectroMart\ElectroMart\frontend'
npm.cmd start
```

Open `http://localhost:4200`, sign in as the existing Admin, choose Inventory. For health, `Invoke-RestMethod -Uri 'http://localhost:8080/actuator/health'` returns `UP`. Do not re-bootstrap the Admin, recreate the database or regenerate signing keys. See [Inventory](INVENTORY.md).

## Previous milestone setup (pricing/barcodes)

This guide targets the verified Windows installation: Java 21, Maven 3.9.10, MySQL Community Server 8.0.40 (service `MySQL80`), Node.js 24.11.0 and npm 11.6.1. The backend includes first-Admin provisioning, seven authentication operations, 25 catalogue operations and seven pricing/barcode operations. The Angular client provides login, account details, password change, catalogue management, selling prices with history, barcode management and exact barcode lookup. Inventory, billing, extra conversions and barcode label printing remain pending.

## Continue after the catalogue is already working

Use these steps when V3 and the catalogue work, as in the current local installation. Stop the backend and Angular development server with **Ctrl+C** in their respective windows. Keep the existing database, Admin and signing keys.

From PowerShell:

```powershell
Set-Location 'C:\Users\raviv\Desktop\ElectroMart\ElectroMart'
git pull --ff-only origin main
git status -sb
Set-Location backend
.\scripts\start-local.ps1 -Mode migrate
```

Enter the saved `electromart_app` and `electromart_migrator` passwords locally. This applies `V4__selling_prices_and_barcodes.sql`, validates all four migrations and exits with `BUILD SUCCESS`. Existing products are retained and start with **Not configured** selling prices and no assigned barcode. V1–V3 remain unchanged. The maintenance command exits normally without starting HTTP.

Return to the repository root and open the MySQL client:

```powershell
Set-Location ..
mysql -u root -p
```

Enter the saved MySQL root password. At the `mysql>` prompt:

```sql
source database/enable-pricing-local.sql;
exit
```

The two grants allow INSERT on price revisions and INSERT/UPDATE on barcode allocations. SELECT and catalogue coordination/product grants already exist. Prices have no runtime UPDATE/DELETE permission, barcode allocations have no runtime DELETE permission, and reapplying the grant script does not change data or passwords.

Start the backend in this PowerShell window:

```powershell
Set-Location backend
.\scripts\start-local.ps1 -BrowserOrigin 'http://localhost:4200'
```

In the frontend window:

```powershell
Set-Location 'C:\Users\raviv\Desktop\ElectroMart\ElectroMart\frontend'
npm.cmd start
```

This milestone does not change package dependencies; the already installed `node_modules` can be reused. On a fresh checkout run `npm.cmd ci` first. In another PowerShell window, `Invoke-RestMethod -Uri 'http://localhost:8080/actuator/health'` should return `UP`.

Open `http://localhost:4200` and use the existing application Admin. Under an existing product, open **Prices & barcodes**. Set a retail price, optionally a wholesale price, explicitly choose whether the configured prices include tax, and enter a reason. Save, reload and inspect the revision history. Assign an existing barcode exactly as printed, or generate an internal identifier. Use **Barcode lookup** in the catalogue navigation to look it up. A deactivated barcode stops resolving and stays reserved. Generated identifiers are not issued GTINs and this increment does not print scannable labels or certify scanner hardware. See [the full pricing/barcode contract](PRICING_AND_BARCODES.md).

## Continue after authentication is already working

If `test-auth-local.ps1` prints PASS for login, current user, refresh and logout, the Admin/bootstrap steps below are already complete. Reuse the existing Admin, database passwords and signing keys. Stop the running backend and Angular dev server with **Ctrl+C** in their windows. Apply the catalogue upgrade in this order:

```powershell
Set-Location 'C:\Users\raviv\Desktop\ElectroMart\ElectroMart'
git pull --ff-only origin main
Set-Location backend
.\scripts\start-local.ps1 -Mode migrate
```

Enter the two saved database account passwords at the masked prompts. The non-web migration command applies pending V3/V4 migrations and exits; it does not start HTTP or change the Admin password. Keep applied migrations unchanged. Return to the repository root and open the MySQL client:

```powershell
Set-Location ..
mysql -u root -p
```

Enter the MySQL root password. At the `mysql>` prompt, run:

```sql
source database/enable-catalog-local.sql;
source database/enable-pricing-local.sql;
exit
```

The script grants catalogue INSERT/UPDATE and INSERT on base product units to `electromart_app`, plus UPDATE on a dedicated constant-row coordination table. It grants no DELETE, DDL, shop/role edits or audit-history edits. V3/V4 must exist before their grant scripts run. The pricing script adds INSERT-only price revisions and INSERT/UPDATE barcodes. Reapplying these grants does not alter data or passwords.

Start the backend in the same PowerShell window:

```powershell
Set-Location backend
.\scripts\start-local.ps1 -BrowserOrigin 'http://localhost:4200'
```

In a second PowerShell window, start the client:

```powershell
Set-Location 'C:\Users\raviv\Desktop\ElectroMart\ElectroMart\frontend'
npm.cmd ci
npm.cmd start
```

Open `http://localhost:4200`, sign in with the existing application Admin and select **Open catalogue**. Create a category, an optional brand and a tax record with the shop's verified rate/effective dates; select an existing unit or create one, then create the product. No tax percentage or HSN classification is assumed. Product creation does not create stock or default prices/barcodes. Open **Prices & barcodes** beneath a product name to configure its selling details. See [catalogue behavior](CATALOGUE.md) and [pricing/barcodes](PRICING_AND_BARCODES.md). No first-Admin bootstrap is needed for this upgrade.

For subsequent smoke tests with that browser origin, run `./scripts/test-auth-local.ps1 -BrowserOrigin 'http://localhost:4200'`. The default for both scripts is still `http://localhost:8080` for backend-only work. New installations should follow sections 1–2 before starting the frontend.

## 1. Upgrade an already-running foundation

These steps apply to the older foundation when `http://localhost:8080/actuator/health` returned `UP`, V1/V2 exist and no Admin has been created. If authentication already works, use the upgrade section above instead. Stop the old backend with Ctrl+C in its server PowerShell window.

From PowerShell, run each command separately:

```powershell
Set-Location 'C:\Users\raviv\Desktop\ElectroMart\ElectroMart'
git pull --ff-only origin main
git status
```

Preserve local changes if Git reports a conflict or refuses a fast-forward. Do not reset the checkout to force this upgrade. Apply all pending migrations, including V3/V4, before granting access to their new tables:

```powershell
Set-Location backend
.\scripts\start-local.ps1 -Mode migrate
Set-Location ..
```

Open MySQL from that repository root:

```powershell
mysql -u root -p
```

Enter the existing MySQL root password at its masked prompt. Inside `mysql>`:

```sql
source database/enable-auth-local.sql;
source database/enable-catalog-local.sql;
source database/enable-pricing-local.sql;
exit
```

These scripts add the required table-level authentication, catalogue and trade writes to `electromart_app`. They do not reset either database account password. They require migrated V1–V4 tables; for a new database use section 2 instead.

Back in PowerShell:

```powershell
Set-Location backend
mvn clean verify
.\scripts\bootstrap-admin.ps1
```

The bootstrap launcher asks for the **existing database account passwords**, then a **new application Admin username/password**, display name and shop details. These are different credentials:

| Prompt | Credential |
|---|---|
| Existing MySQL password for electromart_app | Password generated/set for this database account |
| Existing MySQL password for electromart_migrator | Password generated/set for this migration account |
| Choose the first ElectroMart Admin username/password | New credentials used to log into the application |

Choose an uncommon passphrase with at least 12 Unicode characters and no more than 72 UTF-8 bytes. Passwords are not trimmed, normalized or silently truncated. Usernames are 3–100 ASCII characters, start with a letter/digit, allow letters/digits/dot/underscore/hyphen, and are stored lowercase. Bootstrap uses a locked ADMIN role row and closes permanently once an Admin exists, including an inactive Admin. Re-running it is not a password-reset procedure.

Start the updated backend:

```powershell
.\scripts\start-local.ps1
```

The launcher creates an RSA3072 key pair in `%LOCALAPPDATA%\ElectroMart\secrets` if absent, protects its directory/files, and preserves an existing complete pair. Private keys stay outside Git. An incomplete pair fails instead of silently replacing a key. It then asks for the two saved database passwords and starts the explicit loopback-only `local` profile.

Keep this PowerShell window open. In a second PowerShell window:

```powershell
Invoke-RestMethod -Uri 'http://localhost:8080/actuator/health'
Set-Location 'C:\Users\raviv\Desktop\ElectroMart\ElectroMart\backend'
.\scripts\test-auth-local.ps1
```

The smoke script asks for the **application Admin** username/password and checks login → me → refresh → logout → rejection of the old access token. It prints PASS results without printing credentials, cookies or tokens. It cleans up its session on normal completion and attempts cleanup on failure. It does not log out other devices.

## 2. First setup on an empty development database

From the repository root, open `mysql -u root -p`, then run:

```sql
source database/setup-local.sql;
exit
```

The setup creates `electromart_db` and local `electromart_app` / `electromart_migrator` accounts if absent. MySQL prints a generated password for each newly created account. Save these privately against their account names. Do not share the generated result tables in chat, screenshots or Git. Existing accounts retain their passwords and existing grants; repeated setup is not a reset.

From `backend`, apply migrations through the non-web command:

```powershell
.\scripts\start-local.ps1 -Mode migrate
```

This prompts for both database credentials, runs Flyway without starting HTTP, and exits. Return to the repository root, open MySQL, run `source database/enable-auth-local.sql;`, `source database/enable-catalog-local.sql;` and `source database/enable-pricing-local.sql;`, and exit. Then follow the build/bootstrap/start/smoke commands in section 1.

V1 creates nine identity/session/audit tables and V2 seeds three roles with 51 permissions. V3 adds six catalogue tables and `catalog_write_lock`, plus PCS/MTR/BOX units. V4 adds immutable selling-price revisions and unique barcode allocations, for 18 tables before Flyway history. Migrations contain no user password, shop, product, tax-rate, price or barcode seed; the local bootstrap command creates the first Admin and trusted shop together. Applied V1–V3 were not changed for this milestone.

## 3. Password and startup troubleshooting

Entering a value at the launcher's prompt does not change a MySQL password. MySQL `root`, `electromart_app`, `electromart_migrator` and the application Admin are separate identities.

If the two generated database account passwords were lost, log into the local MySQL client as root and deliberately reset those two accounts:

```sql
ALTER USER 'electromart_app'@'localhost' IDENTIFIED BY RANDOM PASSWORD;
ALTER USER 'electromart_migrator'@'localhost' IDENTIFIED BY RANDOM PASSWORD;
```

Save the newly generated values privately, exit MySQL and restart the launcher with the corresponding values. These commands are for database credential recovery, not application password recovery.

| Result | What to check |
|---|---|
| MySQL 1045 / Access denied | The named database account's password and host; do not substitute the root password |
| Auth 503 immediately after login attempt | Required runtime table grants, database availability and single-shop setup; inspect only sanitized errors |
| CATALOG_STORE_UNAVAILABLE / catalogue 503 | Confirm V3 migrated successfully, then run `enable-catalog-local.sql` from MySQL as the local DBA; check database availability |
| TRADE_STORE_UNAVAILABLE / selling-details 503 | Confirm V4 migrated, then run `enable-pricing-local.sql` from MySQL as the local DBA; confirm earlier catalogue grants and database availability |
| DUPLICATE_BARCODE | The exact code is already reserved, including inactive allocations; check its ownership and use a different correct identifier |
| VERSION_CONFLICT | Another edit changed the record; reload it before reviewing and resubmitting the edit |
| REFERENCED_RECORD | An active product uses this master, or a referenced unit/tax definition is protected; adjust the dependent products first where supported |
| ADMIN_ALREADY_EXISTS | Bootstrap already completed; use the existing Admin account |
| PASSWORD_POLICY | Passphrase bounds or local common-password denylist |
| CSRF_INVALID | Bootstrap a fresh CSRF context before login/refresh/logout; login invalidates the previous context |
| ORIGIN_INVALID | Match the exact browser scheme/host/port; use BrowserOrigin 4200 on both scripts for Angular development, or their unchanged origin 8080 defaults for backend-only tests |
| 409 AUTH_SESSION_EXISTS | Resume the current cookie session or perform CSRF-protected logout before switching accounts |
| 429 RATE_LIMITED | Honor Retry-After; repeated login attempts can also lock the account for 15 minutes |
| 401 after logout/password change | Expected: obtain a new password login |
| Flyway checksum/non-empty schema | Inspect ownership/history; never disable validation, edit applied files or delete history to silence it |
| Port8080 occupied | Stop the previous backend instance before starting another |

If Windows policy blocks a script, use an approved execution method for that machine. Do not change a managed policy to bypass it. Share the error without passwords, tokens, private keys or credential result tables.

## 4. Configuration and transport

| Setting | Purpose |
|---|---|
| ELECTROMART_DB_URL | Optional JDBC URL; defaults to loopback electromart_db with UTC connection/session settings |
| ELECTROMART_DB_USERNAME / ELECTROMART_DB_PASSWORD | Runtime database account |
| ELECTROMART_FLYWAY_USERNAME / ELECTROMART_FLYWAY_PASSWORD | Separate migration/maintenance account |
| ELECTROMART_JWT_PRIVATE_KEY / ELECTROMART_JWT_PUBLIC_KEY | External PKCS8 private / SPKI public PEM paths |
| ELECTROMART_JWT_VERIFICATION_KEYS | Optional comma-separated paths to trusted previous public keys during a bounded rotation overlap |
| ELECTROMART_AUTH_ISSUER | Exact JWT issuer, separate per environment |
| ELECTROMART_ALLOWED_ORIGIN | Exact trusted browser origin |
| SPRING_PROFILES_ACTIVE=local | Explicit loopback HTTP development mode; launcher supplies it |

The launcher saves/restores its process environment and working directory in `finally`. It does not save passwords in configuration files or persistent environment variables. Spring does not automatically load a standalone `.env` file. The optional `-BrowserOrigin` parameter accepts `http://localhost:8080` or `http://localhost:4200`; its default remains 8080.

The local profile binds to `127.0.0.1` and permits non-Secure cookies solely for loopback development. Outside this profile, missing keys/issuer/origin or non-HTTPS origin configuration fails startup. Browser cross-origin CORS is not enabled. Use the same origin or an Angular `/api` development proxy; listing an allowed Origin does not add browser CORS permissions.

Production/LAN use still requires trusted HTTPS, separate migration execution and credentials, operational monitoring, token cleanup, backups/restores and the remaining acceptance gates. This milestone is not a live-shop deployment approval.

## 5. Verification

`mvn clean verify` runs password, JWT, HTTP boundary, catalogue/trade validation and signing-key tests without MySQL. Mockito instrumentation is supplied at test JVM startup, which avoids relying on dynamic self-attachment on modern Java runtimes.

The optional `mvn -Pmysql-it verify` also runs the foundation, authentication, catalogue and trade integration tests. It requires an explicitly disposable **electromart_test** database, migrated tables, equivalent narrow runtime grants, and all five settings:

- ELECTROMART_TEST_DB_URL
- ELECTROMART_TEST_DB_USERNAME
- ELECTROMART_TEST_DB_PASSWORD
- ELECTROMART_TEST_FLYWAY_USERNAME
- ELECTROMART_TEST_FLYWAY_PASSWORD

The URL guard runs before datasource initialization and refuses the development database. CI provisions MySQL 8.0.40, applies migrations via the non-web command, grants the narrow authentication/catalogue/trade permissions and runs these tests. A separate Windows job checks signing-key generation/permissions and parses the PowerShell scripts. Frontend CI runs isolated browser fixtures and a separate real Spring/MySQL catalogue and pricing/barcode workflows. Inspect the matching commit's [CI runs](https://github.com/ravi10299/ElectroMart/actions) for results.

## 6. Version choices and references

Java21 / Spring Boot4.2.0 / Maven3.9.10 / existing MySQL 8.0.40. Connector/J9.7.0 is explicitly selected because its release notes support MySQL 8.0+, while Boot's managed Connector/J26.10.0 requires MySQL8.4+. Flyway and remaining dependencies follow the Boot parent.

Frontend: Angular 21.2.26, Material/CDK 21.2.14, CLI/build 21.2.31, TypeScript 5.9.3 and a checked-in npm lockfile. The project-local CLI supports the installed Node 24.11.0; the global CLI does not choose the project's build version. See the [frontend guide](../frontend/README.md#dependency-status) for dependency audit status and the [Angular compatibility table](https://angular.dev/reference/versions).

- [Spring Boot requirements](https://docs.spring.io/spring-boot/system-requirements.html)
- [Connector/J9.7.0 release notes](https://dev.mysql.com/doc/relnotes/connector-j/en/news-9-7-0.html)
- [Connector/J26.10.0 release notes](https://dev.mysql.com/doc/relnotes/connector-j/en/news-26-10-0.html)
- [MySQL ALTER USER](https://dev.mysql.com/doc/refman/8.0/en/alter-user.html)
- [Implemented authentication](AUTHENTICATION.md)
