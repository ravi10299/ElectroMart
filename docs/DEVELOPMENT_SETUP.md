# ElectroMart local backend setup

This guide starts the backend foundation on the existing Windows development machine. It uses the previously verified Java 21.0.13.1, Maven 3.9.10 and MySQL Community Server 8.0.40 installation. MySQL service `MySQL80` was already running; reinstalling these tools is not part of this step.

## 1. What this milestone provides

The Maven application is `com.electromart:electromart:0.1.0-SNAPSHOT`, with base package `com.electromart`. It contains Spring MVC, JPA, validation, Spring Security, Actuator and Flyway integration. The development server binds to **127.0.0.1:8080**. Its only public route is **GET `/actuator/health`**, returning minimal status without database credentials or component details.

Flyway creates the identity/session persistence foundation and seeds role/permission definitions. Login, JWT issuance, refresh rotation, Admin provisioning, Angular and shop business APIs are subsequent implementation work. There is no usable default application account or login screen. Other HTTP routes are deliberately denied, including requests supplying Basic credentials. The [security design](SECURITY_DESIGN.md) and [RBAC matrix](RBAC_MATRIX.md) describe the eventual implementation; their complete acceptance checklist remains separate from this scaffold.

This configuration is for local development. Keep the loopback binding while authentication and trusted LAN HTTPS are being implemented.

## 2. Version choices

| Component | Selected value |
|---|---|
| Java compilation target | 21 |
| Spring Boot | 4.2.0 |
| Maven available on Windows | 3.9.10 |
| Existing MySQL server | 8.0.40 |
| Connector/J | 9.7.0, explicitly selected with `mysql.version` |
| Flyway and Spring dependencies | Managed by the Spring Boot parent |
| Development database | `electromart_db` |

Spring Boot 4.2.0 supports Java 21 and Maven 3.9.10. Its default Connector/J version is newer than the driver selected here. Oracle's specific Connector/J 26.10.0 release notes require MySQL 8.4 or later; the 9.7.0 release notes explicitly support MySQL 8.0 and later. The override preserves compatibility with the existing server. Redgate lists MySQL 8.0 as a verified Flyway database. These choices should be revisited together when upgrading the database; do not independently replace managed dependency versions. Primary references are linked at the end.

## 3. Pull the project

Open **PowerShell** in the repository root:

```powershell
Set-Location 'C:\Users\raviv\Desktop\ElectroMart\ElectroMart'
```

```powershell
git pull --ff-only origin main
```

```powershell
git status
```

If Git reports local changes or a failed fast-forward, preserve that work and resolve the reported issue before continuing. Do not reset or delete the checkout to force the pull.

## 4. Prepare the local database and two accounts

Stay in the repository root. In **PowerShell**, open the MySQL client:

```powershell
mysql -u root -p
```

Enter the existing MySQL root password at its prompt. Then run the following **inside the MySQL client**, where the prompt is `mysql>`:

```sql
source database/setup-local.sql;
```

The relative path assumes that MySQL was launched from the repository root. The script creates `electromart_db` if absent and creates these host-local accounts if absent:

| Account | Purpose and initial grants |
|---|---|
| `electromart_app` | Application connection; SELECT on `electromart_db` for the current read-only foundation |
| `electromart_migrator` | Flyway connection; scoped SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX and REFERENCES on `electromart_db` |

For newly created accounts, MySQL prints generated passwords in the local console. Save each password privately and identify which account it belongs to. Do not paste those values into chat, screenshots, Git, configuration examples or terminal commands. The application does not use the root account.

The script does not drop a database or reset existing account passwords. If an account already exists, use its existing password; an `IF NOT EXISTS` notice does not mean a new password was generated. Existing grants may be broader than the script's initial grants and need separate inspection rather than a blind reset. If the database already contains unrelated tables, stop and inspect it before starting Flyway; this project must not adopt unrelated data through automatic baselining.

Exit the **MySQL client**:

```sql
exit
```

## 5. Build and run

Back in **PowerShell**:

```powershell
Set-Location backend
```

```powershell
mvn clean verify
```

The normal build runs the web/security tests without requiring a database connection. The first run needs internet access to download Maven dependencies. A successful build ends with `BUILD SUCCESS`; inspect any failure before starting the application. Creating a test file does not itself establish that its test passed.

Start the backend with the provided masked password prompts:

```powershell
.\scripts\start-local.ps1
```

Supply the separate `electromart_app` and `electromart_migrator` passwords when requested. The script supplies credentials through process environment variables, runs `mvn spring-boot:run`, and restores the previous environment values when it exits. Keep this window open while the server runs. Stop it with **Ctrl+C**.

At first startup, Flyway runs the versioned SQL in `backend/src/main/resources/db/migration`. V1 creates nine tables: `users`, `shops`, `roles`, `permissions`, `user_roles`, `role_permissions`, `auth_sessions`, `refresh_tokens` and `audit_logs`. V2 seeds role/permission definitions without user passwords or shop records. Flyway also maintains its own `flyway_schema_history` table. This is the identity foundation, not the entire business schema.

Subsequent starts validate applied migrations and run only new versions. Hibernate uses `ddl-auto=validate`; it does not generate or update the production schema. Never edit an applied migration or use `clean`, automatic baseline or manual history deletion to silence a migration error.

### If PowerShell blocks the script

Keep the machine's execution policy unchanged. If organizational policy permits interactive commands, the following block supplies the same credentials with masked prompts, without executing a `.ps1` file. Run it from `backend`. If policy also prohibits this workflow, use the organization's approved launch method.

```powershell
$names = @('ELECTROMART_DB_USERNAME', 'ELECTROMART_DB_PASSWORD',
           'ELECTROMART_FLYWAY_USERNAME', 'ELECTROMART_FLYWAY_PASSWORD')
$previous = @{}
foreach ($name in $names) {
    $previous[$name] = [Environment]::GetEnvironmentVariable($name, 'Process')
}
$appCredential = Get-Credential -UserName 'electromart_app' -Message 'Local application database account'
$migrationCredential = Get-Credential -UserName 'electromart_migrator' -Message 'Local Flyway database account'
if ($null -eq $appCredential -or $null -eq $migrationCredential) {
    throw 'Both database credentials are required.'
}
try {
    $env:ELECTROMART_DB_USERNAME = $appCredential.UserName
    $env:ELECTROMART_DB_PASSWORD = $appCredential.GetNetworkCredential().Password
    $env:ELECTROMART_FLYWAY_USERNAME = $migrationCredential.UserName
    $env:ELECTROMART_FLYWAY_PASSWORD = $migrationCredential.GetNetworkCredential().Password
    mvn spring-boot:run
} finally {
    foreach ($name in $names) {
        [Environment]::SetEnvironmentVariable($name, $previous[$name], 'Process')
    }
    Remove-Variable appCredential, migrationCredential, previous -ErrorAction SilentlyContinue
}
```

## 6. Check the running backend

Open a **second PowerShell window** and run:

```powershell
Invoke-RestMethod -Uri 'http://localhost:8080/actuator/health'
```

The expected successful result is `status: UP`, corresponding to JSON `{"status":"UP"}`. This checks the running application and its configured health contributors. It does not prove that authentication or sales modules exist. Requests to business routes currently receive `401`/`403`; there is no default username/password that opens them.

## 7. Configuration and troubleshooting

| Variable | Meaning |
|---|---|
| `ELECTROMART_DB_USERNAME` / `ELECTROMART_DB_PASSWORD` | Runtime database credentials; required |
| `ELECTROMART_FLYWAY_USERNAME` / `ELECTROMART_FLYWAY_PASSWORD` | Separate migration credentials; required |
| `ELECTROMART_DB_URL` | Optional JDBC URL; default points to `127.0.0.1:3306/electromart_db` with UTC connection settings |

Spring does not automatically load a standalone `.env` file in this project. Use the launch script or explicitly supplied environment configuration. Do not place passwords in the JDBC URL.

An access-denied error usually identifies a credential/account-host mismatch; verify the correct account locally without sharing its password. Connection refused means the configured MySQL listener is unavailable. An occupied port 8080 requires stopping your earlier application instance or deliberately selecting another local port. A Flyway checksum or non-empty-schema error requires inspecting migration history and schema ownership, not disabling validation. Share only redacted error text when requesting help.

## 8. Optional MySQL integration tests

The separate integration profile requires a **disposable database named `electromart_test`** and separate test accounts. It must never point to `electromart_db` or live shop data. Set `ELECTROMART_TEST_DB_URL`, `ELECTROMART_TEST_DB_USERNAME`, `ELECTROMART_TEST_DB_PASSWORD`, `ELECTROMART_TEST_FLYWAY_USERNAME` and `ELECTROMART_TEST_FLYWAY_PASSWORD` through a controlled test environment, then run from `backend`:

```powershell
mvn -Pmysql-it verify
```

The profile exercises actual MySQL migrations/constraints and application startup. CI uses an isolated MySQL 8.0.40 service. Docker is not required for the ordinary local build or for running against the existing Windows MySQL service. Inspect the actual test report/CI result for evidence; the presence of the workflow is not a successful run.

## Primary version references

- [Spring Boot 4.2.0 release](https://spring.io/blog/2026/11/19/spring-boot-4-2-0-available-now/)
- [Spring Boot requirements](https://docs.spring.io/spring-boot/system-requirements.html)
- [Spring Boot dependency management](https://docs.spring.io/spring-boot/appendix/dependency-versions/coordinates.html)
- [Connector/J 9.7.0: MySQL 8.0 and later](https://dev.mysql.com/doc/relnotes/connector-j/en/news-9-7-0.html)
- [Connector/J 26.10.0: MySQL 8.4 and later](https://dev.mysql.com/doc/relnotes/connector-j/en/news-26-10-0.html)
- [Flyway MySQL support and module](https://documentation.red-gate.com/flyway/reference/database-driver-reference/mysql)
