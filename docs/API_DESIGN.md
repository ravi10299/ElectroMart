# ElectroMart REST API Design

Implementation status: the backend foundation exposes only the separate management route `GET /actuator/health`; the 98 business API operations below remain a draft. [RBAC_MATRIX.md](RBAC_MATRIX.md) and [SECURITY_DESIGN.md](SECURITY_DESIGN.md) define the target permission/authentication refinements before these routes can be enabled. See [development setup](DEVELOPMENT_SETUP.md) for runnable code and its current boundary.
Design baseline; see SRS, HLD, LLD and DATABASE_DESIGN. Base /api/v1; local backend 8080, Angular 4200; production HTTPS. JSON, UTC ISO timestamps, business dates in shop timezone, decimal strings for money/quantity to avoid JS floating point loss. IDs int64 (client must avoid unsafe integer conversion; final serialization to validate).

## Contract
Success envelope success/message/data/timestamp; errors success/code/message/errors/correlationId/timestamp. HTTP 200 success, 400 malformed/validation, 401 missing/expired credentials, 403 forbidden, 404 absent, 409 conflict/duplicate/idempotency mismatch, 422 business rule, 429 throttled, 500 unexpected. Never expose stack traces. Lists zero-based page, size default 20 max 100, allowlisted sort/search. Explicit module filters and report date ranges to finalize. OpenAPI companion contains DTO schemas; generic Object schemas are placeholders requiring refinement before implementation.

## Endpoints
Paths relative to /api/v1. Permission names are proposed; ADMIN all, MANAGER operational management, CASHIER limited POS/customer lookup and permitted payment operations; deny by default. Final permission matrix in security design.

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
| POST | /auth/login | PUBLIC | Login | Token | — |
| POST | /auth/refresh | SESSION | — | Token | — |
| POST | /auth/logout | SESSION | — | Object | — |
| POST | /auth/logout-all | AUTHENTICATED | — | Object | — |
| GET | /auth/me | AUTHENTICATED | — | User | — |
| POST | /auth/change-password | AUTHENTICATED | PasswordChange | Object | — |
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
Login returns short-lived JWT access token in response and rotating refresh token in HttpOnly Secure production SameSite cookie. Angular keeps access token in memory and sends Authorization: Bearer. Refresh/logout use cookie and CSRF protection; login must also enforce origin/CSRF policy as appropriate. Refresh hash stored server-side, rotation/reuse revokes family. Never return password/hash/refresh token in JSON. Logout-all and password change revoke sessions. CORS explicit allowed origins; credentials only where needed. Rate limit login/refresh and sensitive operations. Token TTL and cookie path finalized in security design.

## Business validation
Checkout calculates prices, taxes and totals server-side, validates permissions and stock, locks stock and sequence rows, writes invoice, ledger and payment allocations atomically. Preview is nonbinding. Posted documents immutable; corrections use returns or reversals. Purchase and return posting validate remaining quantities, original document ownership and shop scope. Payment allocation validates party, outstanding and direction. Idempotency key scoped to shop and operation, fingerprint payload, replay result or 409 on mismatch. Validate positive quantities, amounts, unit factors, SKU uniqueness, allowed tax and status values. Use optimistic version checks for mutable records; final concurrency header/DTO convention pending. Error codes include VALIDATION_FAILED, UNAUTHENTICATED, FORBIDDEN, NOT_FOUND, DUPLICATE_SKU, INSUFFICIENT_STOCK, RETURN_LIMIT_EXCEEDED, OVER_ALLOCATION, IDEMPOTENCY_CONFLICT, VERSION_CONFLICT, RATE_LIMITED. Audit actor and correlation ID, never secrets.

## Remaining design work
OpenAPI is an initial machine-readable contract, not runtime-generated or validator-tested. Generic report/settings/barcode/claim/adjustment response schemas, exact required fields, alignment with the approved role matrix, report filters, invoice rendering, draft editing and expense reversal contracts require refinement. GST rules require accountant validation. Offline disconnected sync is excluded. The business endpoints above are not implemented yet.
