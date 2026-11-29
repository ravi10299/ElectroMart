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

The first command runs the normal build and web/security tests without requiring MySQL. The second prompts for the two database passwords, supplies temporary environment configuration and starts the backend. Stop it with Ctrl+C.

From another PowerShell window:

```powershell
Invoke-RestMethod -Uri 'http://localhost:8080/actuator/health'
```

Successful local startup returns `status: UP`. The server binds to `127.0.0.1:8080`, and only GET `/actuator/health` is public. Other routes remain denied; no default account, password, login API or JWT implementation is supplied by this foundation.

## Database and implementation boundaries

Versioned migrations in `src/main/resources/db/migration` are authoritative. They create the identity/session tables and role/permission seed data without inserting staff passwords or shop data. Hibernate validates the schema. Keep existing applied migrations immutable and add new versions for subsequent changes.

The optional `mysql-it` Maven profile requires a disposable `electromart_test` database and explicit test credentials; see the setup guide. Authentication, business modules, Angular and production/LAN deployment remain subsequent work. Security behavior is specified in [SECURITY_DESIGN.md](../docs/SECURITY_DESIGN.md), [RBAC_MATRIX.md](../docs/RBAC_MATRIX.md) and [SECURITY_CHECKLIST.md](../docs/SECURITY_CHECKLIST.md).
