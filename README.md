# ElectroMart

Electrical Shop Management System using Java, Spring Boot, Angular and MySQL for products, inventory, billing, customers, suppliers and sales.

## Current implementation

The **backend and browser authentication milestone** is available in [backend](backend/README.md) and [frontend](frontend/README.md): Java 21, Spring Boot 4.2.0, MySQL/Flyway, local first-Admin provisioning, CSRF-protected login/refresh/logout, RS256 JWTs, current-session authorization, logout-all and password change. Angular 21 and Angular Material provide login, an account workspace and password change, with in-memory credentials and coordinated browser sessions. All business routes remain closed; products, stock, billing and reporting are subsequent work. See [implemented authentication](docs/AUTHENTICATION.md) for the exact code and request flow.

The database foundation contains nine identity/session/audit tables, three roles and explicit permission seeds. Migrations contain no default credentials or shop records; the locked local maintenance command creates the first Admin and shop. Approved business design documents describe the target system; a design entry is not an implemented endpoint.

## Run locally on Windows

Follow [the development setup guide](docs/DEVELOPMENT_SETUP.md) to prepare `electromart_db`, create separate local application/migration accounts and start the server with masked password prompts. It uses the existing Java 21, Maven 3.9.10 and MySQL 8.0.40 installation.

If the backend authentication smoke test already passes, continue with the [frontend launch instructions](frontend/README.md#run-on-windows-after-the-authentication-smoke-test-passes). Restart the backend with `-BrowserOrigin 'http://localhost:4200'`, then run `npm.cmd ci` and `npm.cmd start` in `frontend`. Open `http://localhost:4200` and use the existing application Admin credentials. The existing Node.js 24.11.0/npm 11.6.1 setup is supported; no second Admin bootstrap is needed.

From `backend`, `mvn clean verify` builds the application and runs password, JWT, web-security and signing-key tests. The optional `mysql-it` profile uses an explicitly configured disposable `electromart_test` database; Backend CI runs the authentication concurrency/revocation tests against MySQL 8.0.40 and checks key generation/PowerShell syntax on Windows. The integration configuration guard refuses the development database.

From `frontend`, `npm test` runs the client unit tests and `npm run build` creates the production assets. Frontend CI also runs browser error-path tests and a separate browser smoke test against the real Spring/MySQL stack. See the frontend guide for the distinction between fixture tests, real integration evidence and remaining deployment work.

## Documentation

| Document | Purpose |
|---|---|
| [SRS](docs/SRS.md) | Business requirements and scope |
| [HLD](docs/HLD.md) / [LLD](docs/LLD.md) | Architecture and feature design |
| [Database design](docs/DATABASE_DESIGN.md) / [ER diagram](docs/ER_DIAGRAM.md) | Logical business schema and implemented identity relationships |
| [API design](docs/API_DESIGN.md) / [OpenAPI](docs/openapi.yaml) | Draft business API contracts, pending implementation |
| [Security design](docs/SECURITY_DESIGN.md) / [RBAC matrix](docs/RBAC_MATRIX.md) | Target authentication, session and permission policy |
| [Implemented authentication](docs/AUTHENTICATION.md) | Actual components, routes, credentials, token flow and remaining work |
| [Security checklist](docs/SECURITY_CHECKLIST.md) | Acceptance evidence for the complete security implementation |
| [Development setup](docs/DEVELOPMENT_SETUP.md) | Windows commands, configuration and troubleshooting |

Flyway files in `backend/src/main/resources/db/migration` own schema changes. [database](database/README.md) contains operational setup guidance. Keep credentials outside Git and preserve applied migration history.
