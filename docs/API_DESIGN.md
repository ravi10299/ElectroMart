# ElectroMart REST API Design

Implementation status: **50 operations are implemented: seven authentication, 25 catalogue metadata, seven product pricing/barcode, three inventory physical-count, five supplier, and three goods receiving operations**. The original design inventory contained 103 operations; the goods-receipt slice adds three routes, making **106 tracked operations**, of which **56 remain drafts and are denied**, including for an authenticated ADMIN. The separate management route `GET /actuator/health` is available. The implemented catalogue resources are products, categories, brands, units and tax rates, with base-unit selling prices, price revisions, barcode assignment/deactivation and exact active lookup. Physical counts, supplier master and internal goods receipts are implemented; extra conversions, full tax/payment purchases and billing remain pending. See [SUPPLIERS_AND_RECEIVING.md](SUPPLIERS_AND_RECEIVING.md). See [PRICING_AND_BARCODES.md](PRICING_AND_BARCODES.md) for the pricing boundary, [CATALOGUE.md](CATALOGUE.md) for metadata, [AUTHENTICATION.md](AUTHENTICATION.md) for credentials and sessions, and [RBAC_MATRIX.md](RBAC_MATRIX.md) and [SECURITY_DESIGN.md](SECURITY_DESIGN.md) for access policy.

Design baseline: SRS, HLD, LLD and DATABASE_DESIGN. Base `/api/v1`; local backend 8080, Angular 4200; production HTTPS. JSON, UTC ISO timestamps and shop business dates are retained. Money/quantity use decimal strings in the broader design. **Catalogue IDs and versions are lossless decimal JSON strings** through the dedicated `CatalogId` and `CatalogVersion` schemas; authentication IDs retain their existing numeric schema. Draft modules must finalize their wire types before implementation.

## Contract

Success envelope `success/message/data/timestamp`; errors `success/code/message/errors/correlationId/timestamp`. Auth and catalogue require every envelope field. Their responses include `Cache-Control: no-store`, `Pragma: no-cache` and a server-generated `X-Correlation-Id`. HTTP 200 success, 400 malformed/validation, 401 missing/expired credentials, 403 forbidden, 404 absent, 409 conflict/duplicate/idempotency mismatch, 413 oversized body, 415 unsupported request media type, 428 missing catalogue update precondition, 429 auth throttling, 500 unexpected, and 503 unavailable storage/session capacity. Status 422 is reserved in the draft posting design; the implemented catalogue validation uses 400/409. Never expose stack traces or secret-bearing input. Auth bodies are limited to 4096 bytes and catalogue bodies to 32768 bytes, including chunked requests. Lists are zero-based with size default 20 and maximum 100. OpenAPI contains concrete auth and catalogue schemas; generic business `Object` schemas remain design placeholders.

## Endpoints

Paths are relative to `/api/v1`. The seven `/auth` rows and five CRUD/deactivation patterns for each of `/products`, `/categories`, `/brands`, `/units` and `/tax-rates` describe implemented source. Catalogue list responses wrap their named item DTO in `{items,page,size,totalElements}`. The seven pricing/barcode rows, three inventory rows and five supplier rows are implemented. Three separate **goods receipt** routes `GET/POST /purchases/receipts` and `GET /purchases/receipts/{id}` are implemented; draft `/purchases` routes remain unavailable; [INVENTORY.md](INVENTORY.md) defines stock wire format, idempotency and roles. All other rows are pending; their permission labels do not enable a route. ADMIN and MANAGER manage catalogue metadata, prices and barcode allocations; CASHIER reads active metadata, current configured selling prices and active barcode identifiers. Price history additionally requires `products:write` and an ADMIN/MANAGER role. All unimplemented routes are denied by default.

| Method | Path | Permission | Request DTO | Response data | Idempotency key |
|---|---|---|---|---|---|
| GET | /users | users:read | — | User | — |
| GET | /users/{id} | users:read | — | User | — |
| POST | /users | users:write | UserInput | User | — |
| PUT | /users/{id} | users:write | UserInput | User | — |
| POST | /users/{id}/deactivate | users:write | — | User | — |
| GET | /roles | roles:read | — | Role | — |
| GET | /roles/{id} | roles:read | — | Role | — |
| POST | /roles | roles:write | RoleInput | Role | — |
| PUT | /roles/{id} | roles:write | RoleInput | Role | — |
| POST | /roles/{id}/deactivate | roles:write | — | Role | — |
| GET | /products | products:read | — | Product | — |
| GET | /products/{id} | products:read | — | Product | — |
| POST | /products | products:write | ProductInput | Product | — |
| PUT | /products/{id} | products:write | ProductInput | Product | — |
| POST | /products/{id}/deactivate | products:write | — | Product | — |
| GET | /categories | categories:read | — | Category | — |
| GET | /categories/{id} | categories:read | — | Category | — |
| POST | /categories | categories:write | CategoryInput | Category | — |
| PUT | /categories/{id} | categories:write | CategoryInput | Category | — |
| POST | /categories/{id}/deactivate | categories:write | — | Category | — |
| GET | /brands | brands:read | — | Brand | — |
| GET | /brands/{id} | brands:read | — | Brand | — |
| POST | /brands | brands:write | BrandInput | Brand | — |
| PUT | /brands/{id} | brands:write | BrandInput | Brand | — |
| POST | /brands/{id}/deactivate | brands:write | — | Brand | — |
| GET | /units | units:read | — | Unit | — |
| GET | /units/{id} | units:read | — | Unit | — |
| POST | /units | units:write | UnitInput | Unit | — |
| PUT | /units/{id} | units:write | UnitInput | Unit | — |
| POST | /units/{id}/deactivate | units:write | — | Unit | — |
| GET | /tax-rates | tax-rates:read | — | TaxRate | — |
| GET | /tax-rates/{id} | tax-rates:read | — | TaxRate | — |
| POST | /tax-rates | tax-rates:write | TaxRateInput | TaxRate | — |
| PUT | /tax-rates/{id} | tax-rates:write | TaxRateInput | TaxRate | — |
| POST | /tax-rates/{id}/deactivate | tax-rates:write | — | TaxRate | — |
| GET | /suppliers | suppliers:read | — | Supplier | — |
| GET | /suppliers/{id} | suppliers:read | — | Supplier | — |
| POST | /suppliers | suppliers:write | SupplierInput | Supplier | — |
| PUT | /suppliers/{id} | suppliers:write | SupplierInput | Supplier | — |
| POST | /suppliers/{id}/deactivate | suppliers:write | — | Supplier | — |
| GET | /customers | customers:read | — | Customer | — |
| GET | /customers/{id} | customers:read | — | Customer | — |
| POST | /customers | customers:write | CustomerInput | Customer | — |
| PUT | /customers/{id} | customers:write | CustomerInput | Customer | — |
| POST | /customers/{id}/deactivate | customers:write | — | Customer | — |
| GET | /expenses | expenses:read | — | Expense | — |
| GET | /expenses/{id} | expenses:read | — | Expense | — |
| POST | /expenses | expenses:write | ExpenseInput | Expense | Required |
| POST | /expenses/{id}/post | expenses:post | — | Expense | Required |
| GET | /warranties | warranties:read | — | Warranty | — |
| GET | /warranties/{id} | warranties:read | — | Warranty | — |
| POST | /warranties | warranties:write | WarrantyInput | Warranty | — |
| PUT | /warranties/{id} | warranties:write | WarrantyInput | Warranty | — |
| POST | /warranties/{id}/deactivate | warranties:write | — | Warranty | — |
| GET | /purchases | purchases:read | — | Purchase | — |
| GET | /purchases/{id} | purchases:read | — | Purchase | — |
| POST | /purchases | purchases:write | PurchaseInput | Purchase | Required |
| POST | /purchases/{id}/post | purchases:post | — | Purchase | Required |
| GET | /sales | sales:read | — | Sale | — |
| GET | /sales/{id} | sales:read | — | Sale | — |
| GET | /payments | payments:read | — | Payment | — |
| GET | /payments/{id} | payments:read | — | Payment | — |
| POST | /payments | payments:write | PaymentInput | Payment | Required |
| POST | /payments/{id}/reverse | payments:reverse | — | Payment | Required |
| GET | /sales-returns | sales-returns:read | — | SaleReturn | — |
| GET | /sales-returns/{id} | sales-returns:read | — | SaleReturn | — |
| POST | /sales-returns | sales-returns:write | SaleReturnInput | SaleReturn | Required |
| POST | /sales-returns/{id}/post | sales-returns:post | — | SaleReturn | Required |
| GET | /purchase-returns | purchase-returns:read | — | PurchaseReturn | — |
| GET | /purchase-returns/{id} | purchase-returns:read | — | PurchaseReturn | — |
| POST | /purchase-returns | purchase-returns:write | PurchaseReturnInput | PurchaseReturn | Required |
| POST | /purchase-returns/{id}/post | purchase-returns:post | — | PurchaseReturn | Required |
| GET | /auth/csrf | PUBLIC | — | AuthCsrf | — |
| POST | /auth/login | PUBLIC + CSRF/origin | Login | Token | — |
| POST | /auth/refresh | SESSION | — | Token | — |
| POST | /auth/logout | CSRF/origin; optional session | — | AuthEmpty | — |
| POST | /auth/logout-all | AUTHENTICATED | — | AuthEmpty | — |
| GET | /auth/me | AUTHENTICATED | — | AuthUser | — |
| POST | /auth/change-password | AUTHENTICATED | PasswordChange | AuthEmpty | — |
| POST | /billing/checkout | billing:post | Billing | Sale | Required |
| POST | /billing/preview | billing:read | Billing | Object | — |
| GET | /sales/{id}/invoice | sales:read | — | Object | — |
| GET | /inventory/balances | inventory:read | — | Object | — |
| GET | /inventory/movements | inventory:read | — | Object | — |
| POST | /inventory/adjustments | inventory:adjust | Adjustment | Object | Required |
| GET | /products/{id}/selling-details | products:read | — | SellingDetails | — |
| PUT | /products/{id}/prices | products:write + ADMIN/MANAGER | PriceInput | SellingDetails | — |
| GET | /products/{id}/prices/history | products:write + ADMIN/MANAGER | — | `TradePage<PriceRevision>` | — |
| GET | /products/{id}/barcodes | products:read | — | `TradePage<BarcodeRecord>` | — |
| POST | /products/{id}/barcodes | products:write + ADMIN/MANAGER | BarcodeInput | BarcodeMutation | — |
| POST | /products/{id}/barcodes/{barcodeId}/deactivate | products:write + ADMIN/MANAGER | BarcodeDeactivateInput | BarcodeMutation | — |
| GET | /barcodes/lookup | products:read | — | BarcodeLookup | — |
| POST | /warranties/{id}/claims | warranties:write | Object | Object | — |
| GET | /dashboard | dashboard:read | — | Object | — |
| GET | /reports/sales | reports:read | — | Object | — |
| GET | /reports/purchases | reports:read | — | Object | — |
| GET | /reports/stock | reports:read | — | Object | — |
| GET | /reports/outstanding | reports:read | — | Object | — |
| GET | /reports/expenses | reports:read | — | Object | — |
| GET | /reports/profit | reports:read | — | Object | — |
| GET | /settings | settings:read | — | Object | — |
| PUT | /settings | settings:write | Object | Object | — |
| GET | /audit-logs | audit:read | — | Object | — |

## Authentication

### Request and response contracts

| Operation | Contract |
|---|---|
| `GET /auth/csrf` | Returns `data.token` and `data.headerName="X-CSRF-Token"` with the matching CSRF-only session cookie. It does not authenticate or issue access/refresh credentials. |
| `POST /auth/login` | JSON `{username,password}`. Requires CSRF cookie/header and trusted origin. Returns access-token data, sets the refresh cookie, and invalidates/expires the old CSRF context. An existing active refresh family returns `409 AUTH_SESSION_EXISTS`; resume it or log out before switching accounts. |
| `POST /auth/refresh` | Refresh cookie plus CSRF cookie/header and trusted origin. No request body is needed. Atomically rotates the refresh credential and returns access-token data; the original family deadline and CSRF context remain unchanged. |
| `POST /auth/logout` | CSRF cookie/header and trusted origin; no valid access or refresh credential is required. Revoke a known cookie's family, including a consumed predecessor, then clear refresh/CSRF cookies and context. Missing, unknown, expired or already-revoked cookies receive the same `200` cleanup response with `data: {}`. |
| `POST /auth/logout-all` | Bearer identity only. Increment the current user's security generation and revoke every own family atomically, then clear refresh/CSRF cookies and context. Returns `data: {}`. |
| `GET /auth/me` | Bearer identity only. Returns `id`, `username`, `displayName`, `role`, `permissions`, `shopId` and `mustChangePassword` from current authorized state. The dedicated `AuthUser` schema excludes password hashes, token digests and generic business fields. |
| `POST /auth/change-password` | Bearer identity and JSON `{currentPassword,newPassword}`. Verify the current password, update the hash, clear `mustChangePassword`, increment security generation and revoke all own families atomically. Clear refresh/CSRF cookies/context and return `data: {}`; the next authenticated action requires login again. |

Refresh, logout and logout-all accept no body or an empty JSON object. They do not accept a target user/session ID. Unknown JSON properties are rejected. Auth POST bodies are limited to 4096 bytes and supplied bodies use `application/json`. Password properties are write-only and never echoed.

The `Token` data object requires **all four** fields: `accessToken`, `tokenType="Bearer"`, `expiresIn` (1–900 whole seconds), and UTC `expiresAt`. The JWT uses RS256 with `typ=at+jwt`, a trusted local `kid`, and required `iss`, `aud`, `sub`, `sid`, `shop_id`, `security_version`, `iat`, `nbf`, `exp` and `jti`. Access expiry is clamped to the session deadline. JWT timestamp tolerance is at most 30 seconds; authoritative database expiry is not extended. Every protected request reads current user/session/shop/permissions, and unavailable storage fails with `503`.

### Browser boundary and cookies

Login, refresh and logout require both the framework-generated `X-CSRF-Token` and matching `electromart_csrf_session` cookie. The CSRF session is independent of authentication, expires after 30 minutes idle, and never stores a SecurityContext. Bootstrap again after login, logout, logout-all, password change, session expiry or server restart. Refresh preserves the context. A missing or mismatched context/token returns `403 CSRF_INVALID` before credential side effects.

Those three cookie-credential POSTs also require the exact configured trusted Origin (scheme, host and effective port). When Origin is absent, Referer's parsed origin must prove the same origin. Missing/null/untrusted evidence or unsafe cross-site Fetch Metadata is rejected. Bearer headers are ignored on these public auth routes so a stale access token cannot prevent logout. Me, logout-all and password change require bearer credentials; cookies cannot authenticate them, and the two bearer POSTs do not require CSRF.

Both cookies use `HttpOnly; Secure; SameSite=Strict; Path=/api/v1/auth`, with no Domain. The CSRF cookie has no persistent Max-Age. The refresh credential is 32 random bytes encoded as unpadded base64url; only its SHA-256 digest is persisted. Its cookie Max-Age is the remaining whole seconds of the original seven-day family lifetime. Deletion uses matching cookie attributes with `Max-Age=0`. Multiple `Set-Cookie` fields remain separate and must not be combined with commas. Only the explicit isolated loopback-only `local` profile may disable Secure, using dummy data; other transport combinations fail startup.

Use one browser origin through the application/reverse proxy or the Angular `/api` development proxy. **Cross-origin browser CORS support is not enabled.** The allowed-origin setting validates request provenance; it does not enable cross-origin browser access. The implemented Angular authentication client keeps access and CSRF values in memory, coordinates credential operations across tabs and excludes auth responses from caches. Catalogue requests use its bearer token; cookies alone cannot authenticate catalogue routes. The exact catalogue POST/PUT allowlist is CSRF-exempt, while cookie-authenticated login, refresh and logout retain their existing CSRF/origin checks.

### Credential lifecycle and failures

Usernames are canonical lowercase ASCII, 3–100 characters, starting with a letter/digit and otherwise allowing `[a-z0-9._-]`. Login accepts ASCII uppercase and canonicalizes with `Locale.ROOT`; usernames are not trimmed. Passwords require at least 12 Unicode code points, at most 72 UTF-8 bytes, and no NUL or malformed Unicode. Passwords are not trimmed, normalized, case-changed or truncated. Creation/change also checks the bundled local common-password denylist. New hashes use versioned BCrypt strength 12. There is no default Admin credential or HTTP bootstrap endpoint; the first Admin is created by the local maintenance command.

Five failed password checks within a 15-minute window lock new password login for 15 minutes. Further requests during the lock do not extend it. Unknown, incorrect, inactive and locked accounts receive the same public credential failure. Durable failure counters and audit events commit before that failure is returned.

Refresh consumes exactly one predecessor. Known predecessor reuse revokes the entire family and commits that revocation before returning `401`, including when the user must change their password. There is no reuse grace window or automatic retry after an uncertain timeout. The family always retains its original seven-day expiry. `mustChangePassword=true` allows only me, change-password, logout and logout-all; refresh returns `403 PASSWORD_CHANGE_REQUIRED`. After a page reload/token expiry, perform CSRF-protected logout before a fresh password login to complete the change.

| HTTP status | Auth codes/meaning |
|---|---|
| `400` | `INVALID_REQUEST` for malformed/unknown input; `PASSWORD_POLICY` for rejected new credentials |
| `401` | `INVALID_CREDENTIALS` for login/current-password failures; `UNAUTHENTICATED` for missing, invalid, expired or revoked bearer/refresh credentials |
| `403` | `CSRF_INVALID`, `ORIGIN_INVALID`, or refresh `PASSWORD_CHANGE_REQUIRED`; forbidden operations use `FORBIDDEN` |
| `409` | Login `AUTH_SESSION_EXISTS` |
| `413` / `415` | `REQUEST_TOO_LARGE` / `UNSUPPORTED_MEDIA_TYPE` |
| `429` | `RATE_LIMITED`, with integer-seconds `Retry-After` |
| `503` | `AUTH_STORE_UNAVAILABLE`; unavailable authorization storage or bounded CSRF session capacity |
| `500` | `INTERNAL_ERROR`, without implementation details |

Initial limits are login 30/minute/source, refresh 120/minute/source plus 30/minute/family, CSRF bootstrap 120/minute/source, password change 5/15 minutes/user, and auth traffic 1200/minute globally. Password work has four concurrent workers and a bounded queue. These single-node limits require hardware/shared-LAN validation before live use. Errors do not disclose credentials or automatically prove server-side logout; clients should use the documented cleanup flow. Successful auth does not enable any of the 64 unimplemented business operations.

## Catalogue metadata

### Typed inputs and projections

Create and PUT use the same complete input DTO, with unknown fields and scalar coercion rejected. `active`, `version`, IDs, timestamps, actors and shop IDs are server-owned. Names are stripped, nonblank Unicode text without control characters or malformed Unicode. Codes and SKUs strip surrounding whitespace and normalize ASCII to uppercase using `Locale.ROOT`.

| DTO | Required input | Optional input / constraints |
|---|---|---|
| `CategoryInput`, `BrandInput` | `name` | 1–150 Unicode code points |
| `UnitInput` | `code`, `name`, `fractional` | Code 1–30 ASCII characters, `[A-Z0-9][A-Z0-9._-]*`; name 1–100 code points; strict JSON boolean |
| `TaxRateInput` | `code`, `rate`, `effectiveFrom` | Code 1–50 using the unit-code alphabet; rate is a string from 0 to 100 with up to four decimal places; optional/null `effectiveTo` |
| `ProductInput` | `sku`, `name`, `categoryId`, `baseUnitId`, `taxRateId`, `warrantyMonths` | SKU 1–80 using `[A-Z0-9][A-Z0-9._/-]*`; name 1–200 code points; optional/null `brandId`; optional/null `hsn` becomes `""`, otherwise up to 20 ASCII digits; integer warranty months 0–1200 |

Catalogue IDs and reference IDs are JSON strings representing positive signed BIGINT values; versions are nonnegative BIGINT strings. Neither permits leading zeros, signs or whitespace. Tax rates are decimal strings with no exponent and are returned to four places. Dates are strict valid `YYYY-MM-DD` values in years 1000–9999, with `effectiveTo >= effectiveFrom` when supplied. The rate is metadata; this increment performs no legal tax classification or invoice calculation.

Category and Brand responses have `id,name,active,version`; Unit adds `code,fractional`. TaxRate has `id,code,rate,effectiveFrom,effectiveTo,active,version`. Product has `id,sku,name,categoryId,categoryName,brandId,brandName,baseUnitId,baseUnitCode,baseUnitName,fractional,taxRateId,taxRateCode,taxRate,hsn,warrantyMonths,active,version`. Every response field is required; brand ID/name and tax end date may be null. No catalogue metadata response includes generic `status`/`total`, credentials, costs, prices, stock or profit. Selling prices are provided through the dedicated pricing projections below. These are current master values, not posted invoice snapshots.

### Lists and authorization

All list data is `{items,page,size,totalElements}`. `totalElements` is a numeric JavaScript-safe integer; catalogue IDs/versions remain strings. Only `page` (0–10000, default 0), `size` (1–100, default 20), `search` (literal stripped substring, at most 100 Unicode code points), `active` (exact `true`/`false`) and `sort` are accepted, each at most once. Unknown and duplicate parameters return 400. Sort is exactly `field,asc` or `field,desc`, default `id,desc`; allowed fields are `id,name` for categories/brands, `id,code` for units/tax rates and `id,sku,name` for products. There are no reference filters in this slice.

Admin/Manager may read active and inactive records, with an omitted `active` filter returning both. Cashier requests with omitted/true `active` always apply active-only predicates before counting and paging; explicit `active=false` returns `403 FORBIDDEN`. Cashier detail outside the active projection returns 404. All writes require a current Admin/Manager role and the matching resource permission; all catalogue operations reject `mustChangePassword=true`. IDs, actor and shop are never accepted as authorization evidence from request bodies. Masters are shared by the current single-shop installation, not a new multi-tenant model.

### Versions, references and audit

Single-record responses return HTTP 200 with `ETag: "<version>"`. PUT and deactivate require exactly one strong quoted decimal `If-Match`. Missing returns `428 PRECONDITION_REQUIRED`, malformed/weak/wildcard/list/unquoted/overflow values return `400 INVALID_REQUEST`, and a stale value returns `409 VERSION_CONFLICT`. A state change increments the version. Deactivating an already inactive record with its current version returns the same record without a new mutation or audit event. Deactivate accepts no body or `{}`. There is no hard delete or reactivation route; inactive PUT returns `409 RESOURCE_INACTIVE`.

The token is a record-version precondition for writes. A product version tracks product-owned metadata and accepted pricing/barcode mutations; joined category/brand/unit labels may change after a master rename without a product-version increment. Clients reload reference data and must not use this token as a fingerprint or cache validator for the entire joined JSON. Responses are `no-store`; conditional GET/cache validation is not implemented. Concurrent changes to product-owned fields still cause a stale-version conflict.

Product create requires active category, base unit and tax references and an active brand if supplied. Changed references must also be active. The base unit is immutable, with an implicit `product_units` factor `1.000000` created atomically with the product. Additional conversions are pending. Active product references prevent master deactivation. Referenced unit code/fractional semantics and referenced tax code/rate/effective dates cannot be changed; a unit display name can still change. Unique values remain reserved after deactivation. Tax-rate uniqueness is `(code,effectiveFrom)`.

The catalogue service re-authenticates inside its transaction, retaining current user/session shared locks, then locks the `catalog_write_lock` singleton before mutations and reference checks. Session expiry is checked again after lock acquisition and after mutation/audit work before commit; expiry causes rollback. Metadata and the append-only `CATALOG_CREATE`, `CATALOG_UPDATE` or `CATALOG_DEACTIVATE` audit event commit together. Audit records derive actor/shop/session/correlation from the server and contain before/after metadata without credentials. The runtime has table-level `UPDATE` only on the singleton coordination table for this locking purpose; it receives no shop-write privilege. See [CATALOGUE.md](CATALOGUE.md) for V3 and the separate table grant upgrade.

Catalogue validation/conflict codes are `INVALID_REQUEST`, `INVALID_REFERENCE`, `PRECONDITION_REQUIRED`, `VERSION_CONFLICT`, `DUPLICATE_SKU`, `DUPLICATE_NAME`, `DUPLICATE_CODE`, `RESOURCE_INACTIVE`, `REFERENCED_RECORD` and `BASE_UNIT_IMMUTABLE`, alongside the common authentication/permission/body errors. Storage failures return `503 CATALOG_STORE_UNAVAILABLE` or `AUTH_STORE_UNAVAILABLE`. No posting idempotency key is required, and the client does not automatically retry a write after an uncertain response.

## Product pricing and barcode identifiers

The seven operations above implement the base-unit slice described in [PRICING_AND_BARCODES.md](PRICING_AND_BARCODES.md). They use the existing success/error envelope, bearer-only authentication, no-store headers and strict catalogue string IDs/versions. Trade write bodies have the same 32768-byte `application/json` boundary. Unknown properties, wrong scalar types, unknown query parameters and duplicate query parameters are rejected. No purchase cost, stock, profit, credentials, extra conversions, tax calculation or barcode graphic/printing API is included.

### Prices and immutable history

`GET /products/{id}/selling-details` returns `{product,productUnitId,version,currency,currentPrice}`. `product` is the existing safe Product projection, its version equals the outer version, and currency is `INR`. The base product-unit ID is resolved by the server. Before the first price save, `currentPrice` is null; an explicitly configured zero is a valid price. Admin/Manager may inspect inactive products; Cashier requires an active product and active category/unit/tax/optional brand.

`PUT /products/{id}/prices` requires all of `{retailPrice,wholesalePrice,taxBasis,reason}`. Retail is required and nonnegative. Wholesale is a nonnegative string or explicit null for an unconfigured tier; there is no retail/wholesale ordering rule. Amounts must match `(0|[1-9][0-9]{0,14})(\.[0-9]{1,4})?`, up to `999999999999999.9999`, with no sign, exponent, whitespace, leading zero or numeric JSON coercion. Responses use exactly four decimal places. Excess precision is rejected, not rounded. Tax basis is an explicit `INCLUSIVE` or `EXCLUSIVE`; it records amount meaning without computing tax or setting a legal tax policy. The reason is stripped text with 1–255 Unicode code points and no controls or malformed Unicode.

A `PriceSnapshot` has `id,productVersion,retailPrice,wholesalePrice,taxBasis,changedAt`. The `PriceRevision` history projection additionally has `reason,changedBy,changedByName`. IDs and versions, including the history actor ID, are decimal strings. Timestamps are UTC ISO strings. `changedByName` is the current display name joined for the immutable recorded actor ID. Public selling details exclude reason and actor fields. `productVersion` is the product version at the price change and can be older than the current version after metadata/barcode edits.

Every accepted PUT appends one immutable `product_prices` revision and audit record, including a complete update with unchanged amounts. The current price is the highest revision ID for the trusted shop/base product unit; no separate mutable current-price row exists. Price PUT and history require both `products:write` and an Admin/Manager role. Setting a price requires an active product/references; history may inspect inactive products. The history route accepts only page/size and returns newest ID first.

### Assignment, deactivation and lookup

`POST /products/{id}/barcodes` requires both `{mode,barcode}`. `MANUAL` requires an exact barcode matching `[A-Za-z0-9][A-Za-z0-9._/-]{0,99}`. `GENERATE` requires null and creates `EM` followed by an uppercase UUID without hyphens. Values are opaque internal/existing identifiers; no GTIN/GS1 issuance or barcode symbology validation is implied. No trimming or case/number conversion occurs, so leading zeros and case are preserved. Global uniqueness includes inactive allocations. Existing values and rare generated collisions return `409 DUPLICATE_BARCODE` without a silent write retry.

`BarcodeRecord` has `id,barcode,generated,active,createdAt,deactivatedAt`; the last field is nullable. Assignment and deactivation return `BarcodeMutation` containing `{version,barcode}` with the resulting product version and record. Assignment requires active product/references. Deactivation requires only `{reason}` with the same reason rules as price writes, permits inactive-product cleanup, and verifies that the barcode belongs to the product. Wrong/missing ownership returns 404. Already inactive plus the current product version is a 200 no-op with no version/audit change; the original reason is retained. There is no deletion, reassignment or reactivation route.

Barcode list accepts only page/size/active. Admin/Manager may inspect both states; omitted active returns both. Cashier must have an active product/references and receives only active identifiers for omitted/true active; explicit false is 403. Barcode and price-history pages use `{items,page,size,totalElements,version}`, with page 0–10000 (default 0), size 1–100 (default 20), JavaScript-safe numeric totals and fixed ID-descending order. Scope is applied before counts and pagination. Each page is coherent with its product version; separate requests can observe later versions.

`GET /barcodes/lookup` accepts exactly one `barcode` query parameter and returns `{barcode,sellingDetails}`. The identifier, product and category/unit/tax/optional brand must be active for **all roles**. Missing/inactive matches return 404. The scanner UI accepts text plus Enter; camera access, barcode graphics, label printing and real-hardware certification remain future work.

### Shared versions, authorization and atomicity

All three trade mutations require the current product `If-Match` under the catalogue's strong quoted decimal contract. Price PUT and new barcode assignment increment the product version; deactivation increments it only when the active state changes. Missing/invalid/stale preconditions return 428/400/409 respectively. Selling-details, history/barcode pages, successful mutations and lookup return the product-version ETag. There is no automatic write retry after a conflict or uncertain response. The Angular client requires successful fresh details plus the relevant list/history and an explicit review acknowledgement after an uncertain mutation; barcode recovery resets the status filter to All.

Trade operations re-authenticate inside a 15-second READ_COMMITTED transaction, retain current user/session shared locks, then acquire the existing catalogue fence shared for reads or exclusive for writes. Session expiry is rechecked after the fence and before transaction work returns. The common fence keeps product, references, base unit, price, allocation scope and returned version coherent while existing catalogue writes use the same ordering. Server-derived actor/shop/session identity, permission and must-change-password checks apply to every operation.

Price revisions, barcode state, the product version and allowlisted `PRICE_SET`, `BARCODE_ASSIGN` or `BARCODE_DEACTIVATE` audit entries commit atomically. Price/barcode writes never alter stock or purchase cost. Barcode writes preserve current prices; metadata updates preserve prices and identifiers. V4 supplies the append-only revision/allocation schema and separate narrow runtime grants without changing V1–V3. Storage failures use `503 TRADE_STORE_UNAVAILABLE` or `AUTH_STORE_UNAVAILABLE`. Other relevant codes are `INVALID_REQUEST`, `INVALID_REFERENCE`, `PRECONDITION_REQUIRED`, `VERSION_CONFLICT`, `DUPLICATE_BARCODE`, `RESOURCE_INACTIVE`, `NOT_FOUND` and the common authentication/permission/body errors.

## Pending business validation

The following rules describe unimplemented posting operations. Checkout will calculate prices, taxes and totals server-side, validate permissions and stock, lock stock and sequence rows, and write invoice, ledger and payment allocations atomically. Preview is nonbinding. Posted documents are immutable; corrections use returns or reversals. Purchase and return posting must validate remaining quantities, original document ownership and shop scope. Payment allocation must validate party, outstanding and direction. Posting idempotency keys are scoped to shop and operation, fingerprint the payload, and replay the result or return 409 on mismatch. Positive quantities, amounts, unit factors, SKU uniqueness, allowed tax and status values require validation. Catalogue concurrency is now implemented as above; other modules must finalize their own contracts. Draft codes include `VALIDATION_FAILED`, `INSUFFICIENT_STOCK`, `RETURN_LIMIT_EXCEEDED`, `OVER_ALLOCATION` and `IDEMPOTENCY_CONFLICT`. Audit actor and correlation ID, never secrets.

## Remaining design work

OpenAPI is maintained alongside source, not generated from the running application. It marks seven auth, 25 catalogue metadata and seven pricing/barcode operations as `implemented`, and all 64 remaining operations as `draft-denied`. The auth schemas remain separate from the catalogue string-ID schemas. See the [Backend CI runs](https://github.com/ravi10299/ElectroMart/actions/workflows/backend-ci.yml) for build and test evidence for the reviewed commit. Generic business report/settings/claim/adjustment schemas, remaining required fields and projections, report filters, invoice rendering, draft editing and expense reversal contracts still require refinement. Invoice tax rules require the shop's confirmed requirements. Offline disconnected sync is excluded. The 64 pending operations remain denied even when their future permission name is present in an authenticated session.
