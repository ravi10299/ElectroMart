# ElectroMart

Electrical Shop Management System using Java, Spring Boot, Angular and MySQL for products, inventory, billing, customers, suppliers and sales.

## Current implementation

The initial **backend foundation** is available in [backend](backend/README.md): Java 21, Spring Boot 4.2.0, MySQL configuration, Flyway identity migrations and a closed security boundary. Only `GET /actuator/health` is public. Application login/JWT, Admin provisioning, business modules and Angular are subsequent implementation work.

The database foundation contains nine identity/session/audit tables, three roles and explicit permission seeds. It contains no default user/password, shop records or business transactions. Approved design documents describe the target system; a design entry is not an implemented endpoint.

## Run locally on Windows

Follow [the development setup guide](docs/DEVELOPMENT_SETUP.md) to prepare `electromart_db`, create separate local application/migration accounts and start the server with masked password prompts. It uses the existing Java 21, Maven 3.9.10 and MySQL 8.0.40 installation.

From `backend`, `mvn clean verify` builds the application and runs the web-security tests. The optional `mysql-it` profile uses an explicitly configured disposable `electromart_test` database; Backend CI also runs it against MySQL 8.0.40. Running an integration test against the development or live shop database is prohibited by its configuration guard.

## Documentation

| Document | Purpose |
|---|---|
| [SRS](docs/SRS.md) | Business requirements and scope |
| [HLD](docs/HLD.md) / [LLD](docs/LLD.md) | Architecture and feature design |
| [Database design](docs/DATABASE_DESIGN.md) / [ER diagram](docs/ER_DIAGRAM.md) | Logical business schema and implemented identity relationships |
| [API design](docs/API_DESIGN.md) / [OpenAPI](docs/openapi.yaml) | Draft business API contracts, pending implementation |
| [Security design](docs/SECURITY_DESIGN.md) / [RBAC matrix](docs/RBAC_MATRIX.md) | Target authentication, session and permission policy |
| [Security checklist](docs/SECURITY_CHECKLIST.md) | Acceptance evidence for the complete security implementation |
| [Development setup](docs/DEVELOPMENT_SETUP.md) | Windows commands, configuration and troubleshooting |

Flyway files in `backend/src/main/resources/db/migration` own schema changes. [database](database/README.md) contains operational setup guidance. Keep credentials outside Git and preserve applied migration history.
