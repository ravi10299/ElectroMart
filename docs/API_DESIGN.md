# ElectroMart REST API Design

Implementation status: **seven authentication operations are implemented**. The inventory now has **99 operations: seven auth and 92 business operations**. The 92 business operations remain drafts and are denied by the backend, including for an authenticated ADMIN. The separate management route `GET /actuator/health` is available. [RBAC_MATRIX.md](RBAC_MATRIX.md) and [SECURITY_DESIGN.md](SECURITY_DESIGN.md) define the policy for later business implementation. See [development setup](DEVELOPMENT_SETUP.md) and [authentication implementation](AUTHENTICATION.md) for the runnable boundary.
Design baseline; see SRS, HLD, LLD and DATABASE_DESIGN. Base /api/v1; local backend 8080, Angular 4200; production HTTPS. JSON, UTC ISO timestamps, business dates in shop timezone, decimal strings for money/quantity to avoid JS floating point loss. IDs int64 (client must avoid unsafe integer conversion; final serialization to validate).

## Contract
Success envelope success/message/data/timestamp; errors success/code/message/errors/correlationId/timestamp. Auth success requires all four envelope fields; auth errors require all six fields and currently return an empty `errors` array. Auth responses include `Cache-Control: no-store`, `Pragma: no-cache` and a server-generated `X-Correlation-Id`. HTTP 200 success, 400 malformed/validation, 401 missing/expired credentials, 403 forbidden, 404 absent, 409 conflict/duplicate/idempotency mismatch, 413 oversized auth body, 415 unsupported request media type, 422 business rule, 429 throttled, 500 unexpected, 503 unavailable authorization storage/session capacity. Never expose stack traces or secret-bearing input. Lists zero-based page, size default 20 max 100, allowlisted sort/search. Explicit business filters and report date ranges remain to finalize. OpenAPI contains concrete auth schemas; generic business Object schemas are placeholders requiring refinement before implementation.

## Endpoints
Paths relative to /api/v1. Authentication rows below describe implemented source. Business permission names remain draft labels and do not enable a route; the approved RBAC matrix takes precedence before those operations are implemented. ADMIN has the matrix's administrative permissions, MANAGER operational management, and CASHIER limited POS/customer lookup and permitted payment operations. All unimplemented routes are denied by default.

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
| GET | /barcodes/lookup | products:read | — | Product | — |
| POST | /products/{id}/barcodes | products:write | Object | Object | — |
| PUT | /products/{id}/prices | products:write | Object | Object | — |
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

Use one browser origin through the application/reverse proxy or an Angular `/api` development proxy. **Cross-origin browser CORS support is not enabled by this milestone.** The allowed-origin setting validates request provenance; it does not enable cross-origin browser access. Angular implementation remains pending. Its eventual client must keep access and CSRF values in memory, serialize auth operations across tabs and exclude auth responses from caches.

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

Initial limits are login 30/minute/source, refresh 120/minute/source plus 30/minute/family, CSRF bootstrap 120/minute/source, password change 5/15 minutes/user, and auth traffic 1200/minute globally. Password work has four concurrent workers and a bounded queue. These single-node limits require hardware/shared-LAN validation before live use. Errors do not disclose credentials or automatically prove server-side logout; clients should use the documented cleanup flow. Successful auth does not enable any of the 92 unimplemented business operations.

## Business validation
Checkout calculates prices, taxes and totals server-side, validates permissions and stock, locks stock and sequence rows, writes invoice, ledger and payment allocations atomically. Preview is nonbinding. Posted documents immutable; corrections use returns or reversals. Purchase and return posting validate remaining quantities, original document ownership and shop scope. Payment allocation validates party, outstanding and direction. Idempotency key scoped to shop and operation, fingerprint payload, replay result or 409 on mismatch. Validate positive quantities, amounts, unit factors, SKU uniqueness, allowed tax and status values. Use optimistic version checks for mutable records; final concurrency header/DTO convention pending. Error codes include VALIDATION_FAILED, UNAUTHENTICATED, FORBIDDEN, NOT_FOUND, DUPLICATE_SKU, INSUFFICIENT_STOCK, RETURN_LIMIT_EXCEEDED, OVER_ALLOCATION, IDEMPOTENCY_CONFLICT, VERSION_CONFLICT, RATE_LIMITED. Audit actor and correlation ID, never secrets.

## Remaining design work
OpenAPI is maintained alongside source, not generated from the running application. The seven auth operations have been reconciled with controller/filter/DTO behavior. See the [Backend CI runs](https://github.com/ravi10299/ElectroMart/actions/workflows/backend-ci.yml) for build and test evidence. Local contract checks covered JSON parsing, internal-reference resolution, the operation inventory and Draft4 schema-shape checks for all 51 component schemas; a full OpenAPI schema validator was not run locally. Generic business report/settings/barcode/claim/adjustment schemas, exact business required fields, alignment with the approved role matrix, report filters, invoice rendering, draft editing and expense reversal contracts still require refinement. GST rules require accountant validation. Offline disconnected sync is excluded. The 92 business operations above remain unimplemented and denied.
