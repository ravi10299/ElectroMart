# ElectroMart catalogue metadata

This milestone adds working catalogue management to the authenticated Angular application: products, categories, brands, units and tax rates. Each resource has list, detail, create, update and deactivate operations. This metadata milestone supplies 25 operations. Together with seven authentication and seven [pricing/barcode operations](PRICING_AND_BARCODES.md), **39 of 103 documented operations are implemented**; the remaining 64 remain denied by the backend.

The catalogue records product identity and classification. Base-unit selling prices and barcodes are now provided by the separate [pricing/barcode increment](PRICING_AND_BARCODES.md). Purchase costs, additional unit conversions, opening stock, inventory movements, purchases, billing and invoice tax calculation remain later increments. This is the metadata portion of SRS FR-03, not the completion of the full product, inventory or billing requirements. In particular, creating a product does not create stock or make it ready for billing.

The source contract is in [openapi.yaml](openapi.yaml), with the full endpoint inventory in [API_DESIGN.md](API_DESIGN.md). Authentication continues to use the design described in [AUTHENTICATION.md](AUTHENTICATION.md); the existing Admin account, database passwords and signing keys are reused.

## Upgrade an existing Windows development installation

These steps assume the earlier backend and Angular authentication milestone is already installed. Keep the existing MySQL database and accounts. Stop the running backend and Angular development processes with `Ctrl+C` before updating.

For an installation that already has V3 and a working catalogue, use the [V4 upgrade steps](DEVELOPMENT_SETUP.md#continue-after-the-catalogue-is-already-working). The original catalogue steps below describe its V3 dependency; the current migration command also applies later pending migrations.

### 1. Pull the code and apply V3

In PowerShell:

```powershell
Set-Location 'C:\Users\raviv\Desktop\ElectroMart\ElectroMart'
git pull --ff-only origin main
git status -sb
Set-Location .\backend
.\scripts\start-local.ps1 -Mode migrate
```

Enter the saved passwords for `electromart_app` and `electromart_migrator` at their local prompts. The maintenance command applies pending Flyway migrations, including `V3__catalogue_metadata.sql` and V4, and exits; it does not start the HTTP server. V1 and V2 are unchanged. The previously created Admin account and authentication sessions are retained.

### 2. Enable the narrowly scoped catalogue writes

V3 and V4 must exist before their respective table grants can be applied. Open the local MySQL client as the database administrator:

```powershell
mysql -u root -p
```

At the `mysql>` prompt, run:

```sql
SOURCE C:/Users/raviv/Desktop/ElectroMart/ElectroMart/database/enable-catalog-local.sql;
SELECT version, description, success
FROM electromart_db.flyway_schema_history
ORDER BY installed_rank;
EXIT;
```

Use the MySQL root password only at the local MySQL prompt. The grant script does not change any password. It gives the runtime account `INSERT, UPDATE` on the five mutable catalogue master tables, `INSERT` on `product_units`, and table-level `UPDATE` on `catalog_write_lock`. The pricing grant script separately adds INSERT-only price revisions and INSERT/UPDATE barcode allocations. Existing schema `SELECT` and append-only audit grants remain in use. There is no new runtime permission to delete catalogue records, modify shops or roles, change audit history, or execute DDL.

`catalog_write_lock` contains only the fixed primary-key column `id = 1`. The table-level `UPDATE` grant permits the service's MySQL `SELECT ... FOR UPDATE` coordination read. The service does not change the singleton value. This keeps the shop table read-only while allowing catalogue changes and their reference checks to be serialized.

### 3. Start the backend and Angular application

In the backend PowerShell window:

```powershell
Set-Location 'C:\Users\raviv\Desktop\ElectroMart\ElectroMart\backend'
.\scripts\start-local.ps1 -BrowserOrigin 'http://localhost:4200'
```

In a second PowerShell window:

```powershell
Set-Location 'C:\Users\raviv\Desktop\ElectroMart\ElectroMart\frontend'
npm.cmd ci
npm.cmd start
```

Open `http://localhost:4200` and log in with the existing ElectroMart Admin account. The Angular development proxy sends `/api` requests to the loopback backend; use the same browser origin `http://localhost:4200` throughout the session. The backend is still at `http://localhost:8080`. Neither a second Admin bootstrap nor fresh signing keys are needed for this upgrade.

If the backend is healthy but catalogue operations return `503 CATALOG_STORE_UNAVAILABLE`, check that V3 succeeded and the grants in step 2 were applied to the same database and runtime account. A successful `/actuator/health` response alone does not exercise catalogue permissions.

## Use the screens

The account screen links to the catalogue, and the catalogue header links back to **My account**.

| Screen | Browser route | Purpose |
|---|---|---|
| Products | `/catalog/products` | Search and maintain product identity, classification, unit, tax reference and warranty |
| Categories | `/catalog/categories` | Maintain product categories |
| Brands | `/catalog/brands` | Maintain optional product brands |
| Units | `/catalog/units` | Maintain unit names, codes and whether fractional quantities are allowed |
| Tax rates | `/catalog/tax-rates` | Maintain explicit rate records and their effective dates |

For a new catalogue, create a category, optionally create a brand, choose an appropriate unit, and create the required tax-rate record before adding the product. The migration provides `PCS` (Pieces, whole units), `MTR` (Metre, fractional quantities) and `BOX` (Box, whole units). It does not assume any conversion between them and does not seed products or tax rates. Enter tax metadata from the shop's confirmed requirements; the application does not determine a product's legal tax treatment.

On **Products**, choose **Add**, enter the SKU and name, select the category, optional brand, base unit and tax rate, enter warranty months, and save. HSN may be left empty. Reference pickers search active master records. The base unit becomes read-only after creation. The product form does not ask for stock, opening balances or prices. Open **Prices & barcodes** beneath a product name to manage its selling configuration separately.

Each resource page supports search, status filtering and pagination. Admin and Manager can add, edit and deactivate records. Cashier sees an active, read-only catalogue. Editing uses the version originally loaded by the screen. If another user saves first, the application reports a conflict and offers **Reload latest**; it does not silently overwrite or automatically replay the write. Deactivation requires an explicit confirmation in the screen and retains the record in history.

## Components and request flow

| Component | Responsibility |
|---|---|
| `frontend/src/app/features/catalog/` | Resource pages, product and master forms, active-reference pickers, deactivation confirmation, typed API client and conflict recovery |
| `backend/src/main/java/com/electromart/config/CatalogRoutes.java` | Exact method/path allowlist shared by authorization and bearer-only CSRF exemptions |
| `backend/src/main/java/com/electromart/catalog/CatalogController.java` | HTTP routes, explicit input parsing, success envelopes and entity `ETag` headers |
| `CatalogValidation.java` | Field allowlists, strict JSON types, bounded queries, canonical codes and versions |
| `CatalogModels.java` | Immutable input records and explicit metadata response projections |
| `CatalogService.java` | Current authorization, transactional reference checks, version checks, metadata writes and audit events |
| `backend/src/main/resources/db/migration/V3__catalogue_metadata.sql` | Six catalogue tables and the singleton coordination table |
| `database/enable-catalog-local.sql` | Local DBA grants required by the runtime account after migration |

A catalogue request carries the existing in-memory access token in `Authorization: Bearer ...`. Authentication verifies the token and reads current server-side authorization state. The exact route permission is checked before the controller runs. The controller parses only the allowed fields and passes an immutable input to the service.

The service opens a `READ_COMMITTED` transaction, authenticates the actor again inside that transaction, and checks the current resource permission and password-change restriction. User and session shared locks remain held through the transaction. A mutation also requires the current role to be Admin or Manager, then locks the singleton `catalog_write_lock` row. It rechecks session expiry after acquiring that lock and again after the mutation/audit work before commit, so an expired session cannot finish a write merely because it passed the check before waiting. Within that boundary it checks the expected version and references, writes the metadata, appends an audit event and commits. A failed audit write or expired-session check rolls back the metadata change. The coordination lock prevents concurrent product creation and master deactivation from committing an invalid reference combination.

Catalogue routes require bearer credentials; cookies alone do not authenticate them. Their exact POST/PUT routes are CSRF-exempt because authentication uses the bearer header. The login/refresh/logout cookie boundary remains unchanged. Undeclared methods and routes remain denied, including the three draft barcode/price operations. The resource projection contains no credential, hash, token, purchase cost, price, stock or profit fields.

The current installation contains one trusted shop. Catalogue masters are shared installation data and do not have a client-settable `shopId`. Actor, shop, session, active state, IDs and versions come from the server. This increment does not add multi-tenant isolation.

## HTTP contract

For each resource name `products`, `categories`, `brands`, `units` and `tax-rates`, the base `/api/v1` exposes:

| Method and suffix | Request | Success data |
|---|---|---|
| `GET /{resource}` | Bounded query below | `{items, page, size, totalElements}` |
| `GET /{resource}/{id}` | Catalogue ID in path | One typed record, with `ETag` |
| `POST /{resource}` | Complete input DTO | Created active record, version `"0"`, with `ETag` |
| `PUT /{resource}/{id}` | Complete input DTO and `If-Match` | Updated record and new `ETag` |
| `POST /{resource}/{id}/deactivate` | `If-Match`; no body or `{}` | Inactive record and `ETag` |

All successful operations return HTTP `200` with `{success, message, data, timestamp}`. Errors use `{success, code, message, errors, correlationId, timestamp}`. Catalogue responses use `Cache-Control: no-store`, `Pragma: no-cache` and a server-generated `X-Correlation-Id`. Request bodies are bounded to 32 KiB, including chunked bodies; supplied bodies must use `application/json`. Unknown input fields and scalar coercion are rejected. Metadata writes do not use posting idempotency keys and must not be automatically retried after an uncertain network result; reload/search the state before deciding what to do next.

### Identifiers, versions and paging

Catalogue IDs are decimal **JSON strings**, for example `"12"`; versions are also strings, for example `"0"`. IDs are positive signed 64-bit integers and versions are nonnegative signed 64-bit integers, both bounded by `9223372036854775807`. No signs, leading zeros, whitespace or JSON numeric substitutes are accepted. Authentication IDs retain their earlier numeric contract. Page, size, warranty months and `totalElements` are numbers; `totalElements` is constrained to the JavaScript safe-integer range.

List query parameters are optional and may each appear at most once. Unknown or repeated parameters return `400`.

| Parameter | Contract |
|---|---|
| `page` | Integer 0–10000; default 0 |
| `size` | Integer 1–100; default 20 |
| `search` | Stripped literal substring, at most 100 Unicode code points; no control characters or malformed Unicode |
| `active` | Exactly `true` or `false`; omitted means both statuses for Admin/Manager; Cashier permits omitted/true for active-only data and rejects explicit false with `403 FORBIDDEN` |
| `sort` | Exactly `field,asc` or `field,desc`; default `id,desc` |

Category and brand sort fields are `id,name`; unit and tax-rate fields are `id,code`; product fields are `id,sku,name`. A non-ID sort has an ID tie-breaker in the same direction. Search covers category/brand names, unit name/code, tax-rate code, or product name/SKU. `%`, `_` and `!` are literal search characters, not user-controlled SQL patterns. Active-only predicates apply before the count and page query, and Cashier receives `404` for a record outside the permitted active projection.

### Inputs and record projections

All names are stripped, nonblank Unicode text without control characters or malformed Unicode. Code and SKU normalization strips surrounding whitespace and uppercases ASCII with `Locale.ROOT`. Unlisted input properties, including IDs, versions, active flags, actor/shop IDs, timestamps and price/stock fields, are rejected.

| Input DTO | Required fields | Optional fields and restrictions |
|---|---|---|
| `CategoryInput`, `BrandInput` | `name` | Name 1–150 Unicode code points |
| `UnitInput` | `code`, `name`, `fractional` | Code 1–30 ASCII characters, `[A-Z0-9][A-Z0-9._-]*`; name 1–100 code points; fractional is a JSON boolean |
| `TaxRateInput` | `code`, `rate`, `effectiveFrom` | Code 1–50 with the unit-code alphabet; rate is a decimal string from 0 to 100 with at most four decimal places; optional/null `effectiveTo` |
| `ProductInput` | `sku`, `name`, `categoryId`, `baseUnitId`, `taxRateId`, `warrantyMonths` | SKU 1–80 ASCII characters, `[A-Z0-9][A-Z0-9._/-]*`; name 1–200 code points; optional/null `brandId`; optional/null `hsn` becomes `""`, otherwise up to 20 ASCII digits; warranty months is an integral number 0–1200 |

Tax dates are valid `YYYY-MM-DD` dates in years 1000–9999. An end date cannot precede the start date. Decimal rates have no exponent, sign, leading zeros or surrounding whitespace; responses always use four places, for example `"0.0000"`. Dates are metadata in this increment; no invoice calculation or tax-effective-date selection is performed.

Category and Brand responses contain `id,name,active,version`. Unit additionally contains `code,fractional`. TaxRate contains `id,code,rate,effectiveFrom,effectiveTo,active,version`. Every listed response field is present, with `effectiveTo` nullable. There are no generic `status` or `total` record fields.

Product responses contain `id,sku,name,categoryId,categoryName,brandId,brandName,baseUnitId,baseUnitCode,baseUnitName,fractional,taxRateId,taxRateCode,taxRate,hsn,warrantyMonths,active,version`. Brand ID/name are nullable; the other fields are present and non-null. Reference labels and tax metadata are current master-data values, not historical invoice snapshots.

### Concurrency and deactivation

Single-record responses return the version as a strong quoted decimal `ETag`, such as `ETag: "0"`. Updating or deactivating sends that value as `If-Match: "0"`. Missing `If-Match` returns `428 PRECONDITION_REQUIRED`; malformed, weak, wildcard, multiple, unquoted or overflowing values return `400 INVALID_REQUEST`; a stale version returns `409 VERSION_CONFLICT`. A successful mutation increments the version. Matching deactivation of a record that is already inactive returns the existing record without another version increment or audit event.

This token is the record's write-concurrency version. A product version tracks its product-owned fields; joined category, brand or unit display labels can change independently when a master is renamed. Reload references when displaying current labels, and do not treat the product version as a cache validator or fingerprint of the entire joined response. Responses are `no-store`, and conditional GET/cache validation is not implemented. The version check still prevents overwriting a concurrent change to the product's own fields.

New or changed product references must be active. Unchanged references are retained when reading or updating existing metadata. An active product prevents deactivation of its category, brand, unit or tax rate. Product base units are immutable. A unit already referenced by a product cannot change its code or fractional semantics; its display name may change. A referenced tax rate cannot change its code, rate or effective dates, including when the referencing product is inactive; create a new rate record and change the product reference when terms change. Tax-rate uniqueness is the pair `(code,effectiveFrom)`; unit code, product SKU and category/brand names have their own uniqueness constraints. Deactivation does not release those unique values for reuse.

Inactive records cannot be edited. There is no reactivation or hard-delete route. Creating a product also inserts exactly one implicit `product_units` row for its base unit with factor `1.000000`; no API currently adds other conversion rows.

### Authorization and errors

| Role | Read | Create, update and deactivate |
|---|---|---|
| Admin | Active and inactive metadata | All five resource types |
| Manager | Active and inactive metadata | All five resource types |
| Cashier | Active records only, with the same cost-free projection | Denied |

The corresponding resource permissions are `products:read/write`, `categories:read/write`, `brands:read/write`, `units:read/write` and `tax-rates:read/write`. A session with `mustChangePassword=true` cannot access catalogue operations. Authorization is rechecked against current database state, including revoked or expired sessions; a previously issued JWT cannot bypass revocation.

| Status | Catalogue code or meaning |
|---|---|
| `400` | `INVALID_REQUEST`, `INVALID_REFERENCE` |
| `401` | `UNAUTHENTICATED` |
| `403` | `FORBIDDEN`, `PASSWORD_CHANGE_REQUIRED` |
| `404` | `NOT_FOUND`, including records outside Cashier's active projection |
| `409` | `VERSION_CONFLICT`, `DUPLICATE_SKU`, `DUPLICATE_NAME`, `DUPLICATE_CODE`, `RESOURCE_INACTIVE`, `REFERENCED_RECORD`, `BASE_UNIT_IMMUTABLE` |
| `413` / `415` | `REQUEST_TOO_LARGE` / `UNSUPPORTED_MEDIA_TYPE` |
| `428` | `PRECONDITION_REQUIRED` |
| `500` | `INTERNAL_ERROR`, with no SQL or stack trace in the response |
| `503` | `CATALOG_STORE_UNAVAILABLE` or `AUTH_STORE_UNAVAILABLE` |

## Database and audit boundary

V3 creates `categories`, `brands`, `units`, `tax_rates`, `products`, `product_units` and `catalog_write_lock`: seven new tables, bringing the application/infrastructure total to 16, excluding Flyway history. All use InnoDB. Reference foreign keys prevent removal of referenced data. The five mutable master tables retain server-owned creation/update timestamps, actor IDs, `active` and `version`; HTTP DTOs expose only their approved metadata projection.

Every successful create, update or state-changing deactivation appends `CATALOG_CREATE`, `CATALOG_UPDATE` or `CATALOG_DEACTIVATE` to `audit_logs` in the same transaction. The event records the server-derived actor/shop/session, entity identity, correlation ID, before/after metadata, resulting version and timestamp. The event contains no credentials or tokens. The runtime account can append audit events but cannot change their history.

## Verification and remaining work

Run backend verification from `backend` with Java 21 and Maven. The MySQL integration tests require the database service and test configuration used by [Backend CI](https://github.com/ravi10299/ElectroMart/actions/workflows/backend-ci.yml). Angular unit tests/build run from `frontend` using its pinned lockfile. The workflow run for the reviewed commit is the evidence of which checks passed; the commands and contracts in this document do not themselves assert that a run passed.

For a local functional check after upgrading, verify health, sign in using the existing account, open all five resource pages, create the required masters and a product using non-production data, edit the product, and verify that deactivating a referenced master is blocked. The catalogue does not create a Cashier or Manager account; user management remains a later increment. Do not infer those role checks from an Admin-only browser test; use the automated authorization coverage.

Later work must supply product price and barcode contracts, additional unit conversions, inventory posting, purchases, billing and tax calculation, and the other pending business routes. Those routes remain denied until their own persistence, authorization, validation and transaction rules are implemented and verified.
