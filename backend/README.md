# ElectroMart backend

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

The first command runs the normal build and password/JWT/web/key tests without requiring MySQL. Before the first authenticated startup, follow the setup guide to grant narrow runtime authentication writes and run `.\scripts\bootstrap-admin.ps1`. The start launcher prompts for the two existing database passwords, provisions/preserves an external signing key, supplies temporary loopback-development configuration and starts the backend. Stop it with Ctrl+C.

From another PowerShell window:

```powershell
Invoke-RestMethod -Uri 'http://localhost:8080/actuator/health'
```

Successful local startup returns `status: UP`. The server binds to `127.0.0.1:8080`. Seven auth routes implement CSRF bootstrap, login, refresh, logout, me, logout-all and password change. Run `.\scripts\test-auth-local.ps1` in the second window to verify the complete login/refresh/logout cycle without printing tokens. All unimplemented business routes remain denied, including for Admin. There is no default application password.

## Database and implementation boundaries

Versioned migrations in `src/main/resources/db/migration` are authoritative. They create the identity/session tables and role/permission seed data without inserting staff passwords or shop data. Hibernate validates the schema. Keep existing applied migrations immutable and add new versions for subsequent changes.

The optional `mysql-it` Maven profile requires a disposable `electromart_test` database and explicit test credentials; see the setup guide. The [Angular client](../frontend/README.md) now supplies login, account and password-change screens. For its development proxy, start the backend with `./scripts/start-local.ps1 -BrowserOrigin 'http://localhost:4200'`; use the same parameter with `test-auth-local.ps1`. Omitting it preserves the backend-only origin 8080 default. Business modules and production/LAN deployment remain subsequent work. Actual authentication is explained in [AUTHENTICATION.md](../docs/AUTHENTICATION.md); the broader target remains in [SECURITY_DESIGN.md](../docs/SECURITY_DESIGN.md), [RBAC_MATRIX.md](../docs/RBAC_MATRIX.md) and [SECURITY_CHECKLIST.md](../docs/SECURITY_CHECKLIST.md).
