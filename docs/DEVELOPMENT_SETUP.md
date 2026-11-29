# ElectroMart local development setup

This guide targets the verified Windows installation: Java 21, Maven 3.9.10 and MySQL Community Server 8.0.40 (service `MySQL80`). The backend now includes first-Admin provisioning and seven authentication endpoints. Angular and business modules remain pending.

## 1. Upgrade an already-running foundation

These steps apply when `http://localhost:8080/actuator/health` already returned `UP` and V1/V2 tables exist. Stop the old backend with Ctrl+C in its server PowerShell window.

From PowerShell, run each command separately:

```powershell
Set-Location 'C:\Users\raviv\Desktop\ElectroMart\ElectroMart'
git pull --ff-only origin main
git status
```

Preserve local changes if Git reports a conflict or refuses a fast-forward. Do not reset the checkout to force this upgrade.

Open MySQL from that repository root:

```powershell
mysql -u root -p
```

Enter the existing MySQL root password at its masked prompt. Inside `mysql>`:

```sql
source database/enable-auth-local.sql;
exit
```

This adds only the required table-level authentication writes to `electromart_app`. It does not reset either database account password. It requires the existing V1/V2 tables; for a new database use section 2 instead.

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

This prompts for both database credentials, runs Flyway without starting HTTP, and exits. Return to the repository root, open MySQL, run `source database/enable-auth-local.sql;`, and exit. Then follow the build/bootstrap/start/smoke commands in section 1.

V1 creates nine identity/session/audit tables and V2 seeds three roles with 51 permissions. Flyway also creates its history table. Migrations contain no user password or shop seed; the local bootstrap command creates the first Admin and trusted shop together. No applied migration was changed for this milestone.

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
| ADMIN_ALREADY_EXISTS | Bootstrap already completed; use the existing Admin account |
| PASSWORD_POLICY | Passphrase bounds or local common-password denylist |
| CSRF_INVALID | Bootstrap a fresh CSRF context before login/refresh/logout; login invalidates the previous context |
| ORIGIN_INVALID | Exact configured scheme/host/port; the smoke script uses localhost:8080 |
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

The launcher saves/restores its process environment and working directory in `finally`. It does not save passwords in configuration files or persistent environment variables. Spring does not automatically load a standalone `.env` file.

The local profile binds to `127.0.0.1` and permits non-Secure cookies solely for loopback development. Outside this profile, missing keys/issuer/origin or non-HTTPS origin configuration fails startup. Browser cross-origin CORS is not enabled. Use the same origin or an Angular `/api` development proxy; listing an allowed Origin does not add browser CORS permissions.

Production/LAN use still requires trusted HTTPS, separate migration execution and credentials, operational monitoring, token cleanup, backups/restores and the remaining acceptance gates. This milestone is not a live-shop deployment approval.

## 5. Verification

`mvn clean verify` runs password, JWT, HTTP boundary and signing-key tests without MySQL. Mockito instrumentation is supplied at test JVM startup, which avoids relying on dynamic self-attachment on modern Java runtimes.

The optional `mvn -Pmysql-it verify` also runs the foundation and authentication integration tests. It requires an explicitly disposable **electromart_test** database, migrated tables, equivalent narrow runtime grants, and all five settings:

- ELECTROMART_TEST_DB_URL
- ELECTROMART_TEST_DB_USERNAME
- ELECTROMART_TEST_DB_PASSWORD
- ELECTROMART_TEST_FLYWAY_USERNAME
- ELECTROMART_TEST_FLYWAY_PASSWORD

The URL guard runs before datasource initialization and refuses the development database. CI provisions MySQL8.0.40, applies migrations via the non-web command, grants only authentication writes and runs these tests. A separate Windows job checks signing-key generation/permissions and parses the PowerShell scripts. Inspect the actual [Backend CI runs](https://github.com/ravi10299/ElectroMart/actions) for results.

## 6. Version choices and references

Java21 / Spring Boot4.2.0 / Maven3.9.10 / existing MySQL8.0.40. Connector/J9.7.0 is explicitly selected because its release notes support MySQL8.0+, while Boot's managed Connector/J26.10.0 requires MySQL8.4+. Flyway and remaining dependencies follow the Boot parent.

- [Spring Boot requirements](https://docs.spring.io/spring-boot/system-requirements.html)
- [Connector/J9.7.0 release notes](https://dev.mysql.com/doc/relnotes/connector-j/en/news-9-7-0.html)
- [Connector/J26.10.0 release notes](https://dev.mysql.com/doc/relnotes/connector-j/en/news-26-10-0.html)
- [MySQL ALTER USER](https://dev.mysql.com/doc/refman/8.0/en/alter-user.html)
- [Implemented authentication](AUTHENTICATION.md)
