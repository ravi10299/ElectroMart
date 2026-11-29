# ElectroMart

Electrical Shop Management System using Java, Spring Boot, Angular and MySQL for products, inventory, billing, customers, suppliers and sales.

## Current implementation

The **backend and authentication milestone** is available in [backend](backend/README.md): Java 21, Spring Boot 4.2.0, MySQL/Flyway, local first-Admin provisioning, CSRF-protected login/refresh/logout, RS256 JWTs, current-session authorization, logout-all and password change. All business routes remain closed; Angular and business modules are subsequent work. See [implemented authentication](docs/AUTHENTICATION.md) for the exact code and request flow.

The database foundation contains nine identity/session/audit tables, three roles and explicit permission seeds. Migrations contain no default credentials or shop records; the locked local maintenance command creates the first Admin and shop. Approved business design documents describe the target system; a design entry is not an implemented endpoint.

## Run locally on Windows

Follow [the development setup guide](docs/DEVELOPMENT_SETUP.md) to prepare `electromart_db`, create separate local application/migration accounts and start the server with masked password prompts. It uses the existing Java 21, Maven 3.9.10 and MySQL 8.0.40 installation.

From `backend`, `mvn clean verify` builds the application and runs password, JWT, web-security and signing-key tests. The optional `mysql-it` profile uses an explicitly configured disposable `electromart_test` database; Backend CI runs the authentication concurrency/revocation tests against MySQL 8.0.40 and checks key generation/PowerShell syntax on Windows. The integration configuration guard refuses the development database.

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
