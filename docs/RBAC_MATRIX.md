# ElectroMart Role and Permission Matrix

Version 1.1 | Current auth/catalogue/trade policy and remaining design baseline | Approved roles: ADMIN, MANAGER, CASHIER

References: [Security design](SECURITY_DESIGN.md), [security checklist](SECURITY_CHECKLIST.md), [SRS](SRS.md), [API design](API_DESIGN.md), [OpenAPI](openapi.yaml), [database design](DATABASE_DESIGN.md).

## 1. Status and interpretation

Original matrix maps 103 operations; with three added goods receipt routes there are **106 tracked operations**, of which **50 are implemented**: seven authentication, 25 catalogue, seven pricing/barcode, three stock inventory, five supplier, and three goods receiving. The other **56 remain draft-denied for every role**. See [implemented supplier/receiving contract](SUPPLIERS_AND_RECEIVING.md). The role allowances for those future operations describe their target policy only; a seeded permission does not open an endpoint. Implemented routes require fresh user/session/role/permission checks, their field and record scope, and business invariants. The catalogue/trade notes below refine older broad business labels. Current API status is also recorded per operation in [OpenAPI](openapi.yaml).

**Allow** means the operation is permitted only after authentication, current-session validation, shop and record scope, field restrictions and business rules pass. **Scoped** adds the cashier restrictions in section 3. **Deny** means the role has no grant. **Disabled** means the route is an unimplemented placeholder that must remain unavailable to every role at initial launch. No role can bypass posted-record immutability, stock limits, payment reconciliation or required audit records.

Use exactly one active built-in business role per user at initial launch. Permission grants are explicit, version-controlled seeds; there is no wildcard ADMIN permission, arbitrary client-supplied permission or union of stacked roles. ADMIN receives all supported grants listed here, including the separately listed sensitive grants. Custom roles and interactive edits to built-in role definitions require a subsequent validated contract and policy review. User administration can assign one of the three seeded roles without enabling role-definition mutation.

## 2. Role overview

| Area | ADMIN | MANAGER | CASHIER |
|---|---|---|---|
| Dashboard | Shop summary, including approved profit metrics | Operational summary; no profit metrics | Own sales/collections and stock availability |
| Users and role assignment | Manage, subject to last-admin protection | Deny | Deny |
| Products, categories, brands, units, tax rates | Manage | Manage | Read active POS data |
| Inventory | Read and adjust | Read and adjust | Read quantities and sanitized movements |
| Suppliers and purchases | Manage | Manage | Deny |
| Customers | Create, read, update, deactivate | Create, read, update, deactivate | Create and read billing details |
| Billing/POS | Preview and checkout | Preview and checkout | Preview and checkout at configured prices |
| Sales and invoice printing | Shop records | Shop records | Own-created sales only |
| Payments | Collect, disburse, allocate, reverse | Collect, disburse, allocate, reverse | Own incoming sale receipts; own-sale collections |
| Returns and expenses | Manage and post | Manage and post | Deny |
| Warranty | Manage | Manage | Read service details |
| Operational reports | Allow | Allow | Deny |
| Profit/margin reports | Allow | Deny | Deny |
| Settings | Read and update | Deny | Deny |
| Audit | Read sanitized records | Deny | Deny |
| Backups and restore | Authorized operational procedure | Deny | Deny |

Manager purchase processing requires supplier prices and inventory carrying costs. Restricting the profit report prevents direct access to compiled profit and margin views; it cannot prevent a manager from inferring business performance from legitimately available operational figures. Never describe this policy as complete secrecy of inferable profit.

## 3. Shared enforcement and cashier scope

### Identity, shop and record scope

- Every protected request uses a validated principal and current server-side user/session state as defined in the security design. Do not authorize from an unverified token, a stale role claim or Angular guards alone. A user with `must_change_password=true` has no business-module permissions regardless of assigned role; only the restricted authentication actions defined in the security design are available until password change completes.
- The initial deployment serves one shop. Resolve that shop from trusted deployment/session configuration; never trust a request's `shopId`, `createdBy`, `actorId`, role or permission fields. Reject attempted writes to server-owned fields. Transactional records and their parent/child links must belong to that shop.
- The logical schema has shared master tables without `shop_id`, including products, customers and suppliers. They belong to the single-shop installation; no multi-tenant isolation is claimed. Add explicit membership and master-data scope before serving another shop from the same database.
- For CASHIER, an owned sale has immutable `sales.created_by = principal.userId`. An owned payment has immutable `payments.created_by = principal.userId`, is an incoming receipt, and is allocated only to sale documents that cashier may collect. Checkout must assign both creator fields on the server. Ownership does not change after a later edit.
- Cashiers can list, inspect and reprint only their own sales. They can collect remaining amounts only against their own posted sales; allocations to other staff's sales are rejected. A manager/admin handles another cashier's historical credit collection or reprint. There is no implicit exception for guessing an invoice ID or entering an invoice number.
- Cashier warranty lookup is shop-wide because service enquiries may concern older sales. Return only the warranty service projection described below, without expanding the underlying sale, payment, supplier or cost record. Read access does not grant claim creation or alteration.
- Apply row predicates before pagination, totals, counts, sorting and export. A protected route without its required capability returns `403`; an otherwise permitted object lookup outside the caller's record scope returns `404` without disclosing its existence. Missing or invalid authentication returns `401`.

### Fields and actions

| Projection or action | Cashier policy | Manager policy |
|---|---|---|
| Product/barcode lookup | SKU, name, brand/category, existing base unit, current configured retail/wholesale prices, tax/HSN and warranty; no change reasons/actors, supplier or purchase cost. Extra conversions remain pending | Same safe selling projection; price history is a separate products:write operation |
| Inventory balance/movement | Quantities, unit, occurrence time and generic movement type; no average/unit cost, monetary value, supplier, counterparty or inaccessible source-document identifiers | Operational quantities, costs and source references within shop |
| Customer list/detail/create | Minimum billing identity/contact/address/GSTIN; selected customer's details for billing; no financial ledger, credit-limit administration, opening balance, edit or deactivate | Approved customer fields and operational balances |
| Sale/invoice | Own sale's customer-facing items, selling prices, tax, totals and payment status; no cost or margin fields | Shop sales; no `sale_items.unit_cost`, per-line margin or aggregate profit in sale responses |
| Payment | Own receipt, method, reference, amount and permitted sale allocation; no supplier/disbursement or unrelated account history | Shop payment and reconciliation data |
| Warranty | Product, serial number, coverage dates, terms and sanitized claim status; no customer contact list, invoice expansion, supplier or cost | Operational warranty/claim records |
| Dashboard | Own sales and own collections for selected bounded period; low-stock quantity alerts; no shop-wide revenue, expenses, payables, costs or profit | Shop operational summaries; no compiled profit/margin |
| Prices/discounts at checkout | Choose configured retail/wholesale price tier and server-established offers; no arbitrary price, tax or discretionary discount override | Catalog pricing can be maintained; discretionary checkout overrides remain disabled until a specific audited policy exists |

Use allowlisted response DTOs and request fields, including nested items and allocations. Never serialize persistence entities or hide privileged fields only in the UI. Product/search responses, validation errors, CSV/PDF exports, print endpoints, dashboard aggregates and idempotency replays must apply the same restrictions. Filtered sorting must not expose an otherwise hidden cost or balance through result ordering. Customer lists are bounded, searchable billing lookups; bulk customer exports are not granted to cashiers.

No application response exposes password hashes, refresh-token hashes, signing secrets or backup credentials to any role. ADMIN's financial visibility does not change this rule.

### Payments, checkout and replay

`payments:collect` permits positive incoming receipts allocated to eligible posted sales. For a cashier, every target sale must be owned, have compatible customer/currency/shop, and have sufficient outstanding balance under transactional locks. Anonymous immediate checkout receipts may have no customer; later credit collection requires an identified matching customer. Credit is an outstanding amount, never a fabricated cash payment.

`payments:write` permits the separately validated manager/admin disbursement and other payment workflows. At `POST /payments`, choose the required capability from the validated operation type; do not use a blanket `collect OR write` check that lets a collector submit an outgoing supplier payment. CASHIER cannot set reversal references, issue refunds, pay suppliers, post returns or create arbitrary unapplied opening balances. `payments:reverse` is a separate grant.

Checkout's embedded payment list follows the same collection rules. Reject client-supplied costs, negative quantities, unauthorized discount/price overrides, refund directions and cross-party allocations. `billing:post` does not authorize any nested administrative action. Recalculate totals from server data and retain ordinary business locks and idempotency rules.

Authorize the caller and current target records before returning an idempotent replay. Bind each idempotency record to its initiating user in addition to shop/operation/key, and reject cross-user key reuse without revealing the earlier response. Store a result reference and rebuild the permitted projection; never replay a cached full ADMIN response to a cashier. Reusing a key must not extend permissions after a role change.

## 4. Complete current endpoint mapping

All paths are relative to `/api/v1`. Each row maps one current method/path exactly once. `Self` refers only to the authenticated user's identity or sessions. `PUBLIC` and `SESSION` are authentication modes, not grants stored in `permissions`; CSRF, origin, throttling and token rules still apply. For logout, `SESSION` describes cookie handling rather than a requirement for a valid cookie: an absent, expired or revoked cookie still receives the same cleanup response after CSRF/origin checks.

### 4.1 Identity and role administration

| Method | Path | Required capability/mode | ADMIN | MANAGER | CASHIER | Additional rule |
|---|---|---|---|---|---|---|
| GET | `/users` | `users:read` | Allow | Deny | Deny | Admin DTO |
| POST | `/users` | `users:write` | Allow | Deny | Deny | Last-admin and revocation rules |
| GET | `/users/{id}` | `users:read` | Allow | Deny | Deny | Admin DTO |
| PUT | `/users/{id}` | `users:write` | Allow | Deny | Deny | Last-admin and revocation rules |
| POST | `/users/{id}/deactivate` | `users:write` | Allow | Deny | Deny | Last-admin and revocation rules |
| GET | `/roles` | `roles:read` | Allow | Deny | Deny | Seeded roles only |
| POST | `/roles` | `roles:write` | Disabled | Disabled | Disabled | Fixed roles; route disabled |
| GET | `/roles/{id}` | `roles:read` | Allow | Deny | Deny | Seeded roles only |
| PUT | `/roles/{id}` | `roles:write` | Disabled | Disabled | Disabled | Fixed roles; route disabled |
| POST | `/roles/{id}/deactivate` | `roles:write` | Disabled | Disabled | Disabled | Fixed roles; route disabled |

### 4.2 Catalog and master data

| Method | Path | Required capability/mode | ADMIN | MANAGER | CASHIER | Additional rule |
|---|---|---|---|---|---|---|
| GET | `/products` | `products:read` | Allow | Allow | Scoped | Safe active POS projection |
| POST | `/products` | `products:write` | Allow | Allow | Deny | Preserve referenced history |
| GET | `/products/{id}` | `products:read` | Allow | Allow | Scoped | Safe active POS projection |
| PUT | `/products/{id}` | `products:write` | Allow | Allow | Deny | Preserve referenced history |
| POST | `/products/{id}/deactivate` | `products:write` | Allow | Allow | Deny | Preserve referenced history |
| GET | `/categories` | `categories:read` | Allow | Allow | Scoped | Safe active POS projection |
| POST | `/categories` | `categories:write` | Allow | Allow | Deny | Preserve referenced history |
| GET | `/categories/{id}` | `categories:read` | Allow | Allow | Scoped | Safe active POS projection |
| PUT | `/categories/{id}` | `categories:write` | Allow | Allow | Deny | Preserve referenced history |
| POST | `/categories/{id}/deactivate` | `categories:write` | Allow | Allow | Deny | Preserve referenced history |
| GET | `/brands` | `brands:read` | Allow | Allow | Scoped | Safe active POS projection |
| POST | `/brands` | `brands:write` | Allow | Allow | Deny | Preserve referenced history |
| GET | `/brands/{id}` | `brands:read` | Allow | Allow | Scoped | Safe active POS projection |
| PUT | `/brands/{id}` | `brands:write` | Allow | Allow | Deny | Preserve referenced history |
| POST | `/brands/{id}/deactivate` | `brands:write` | Allow | Allow | Deny | Preserve referenced history |
| GET | `/units` | `units:read` | Allow | Allow | Scoped | Safe active POS projection |
| POST | `/units` | `units:write` | Allow | Allow | Deny | Preserve referenced history |
| GET | `/units/{id}` | `units:read` | Allow | Allow | Scoped | Safe active POS projection |
| PUT | `/units/{id}` | `units:write` | Allow | Allow | Deny | Preserve referenced history |
| POST | `/units/{id}/deactivate` | `units:write` | Allow | Allow | Deny | Preserve referenced history |
| GET | `/tax-rates` | `tax-rates:read` | Allow | Allow | Scoped | Safe active POS projection |
| POST | `/tax-rates` | `tax-rates:write` | Allow | Allow | Deny | Preserve referenced history |
| GET | `/tax-rates/{id}` | `tax-rates:read` | Allow | Allow | Scoped | Safe active POS projection |
| PUT | `/tax-rates/{id}` | `tax-rates:write` | Allow | Allow | Deny | Preserve referenced history |
| POST | `/tax-rates/{id}/deactivate` | `tax-rates:write` | Allow | Allow | Deny | Preserve referenced history |
| GET | `/suppliers` | `suppliers:read` | Allow | Allow | Deny | Shop scope |
| POST | `/suppliers` | `suppliers:write` | Allow | Allow | Deny | Shop scope |
| GET | `/suppliers/{id}` | `suppliers:read` | Allow | Allow | Deny | Shop scope |
| PUT | `/suppliers/{id}` | `suppliers:write` | Allow | Allow | Deny | Shop scope |
| POST | `/suppliers/{id}/deactivate` | `suppliers:write` | Allow | Allow | Deny | Shop scope |
| GET | `/customers` | `customers:read` | Allow | Allow | Scoped | Safe billing projection |
| POST | `/customers` | `customers:create` | Allow | Allow | Scoped | Billing fields only; no balance/credit/role fields |
| GET | `/customers/{id}` | `customers:read` | Allow | Allow | Scoped | Safe billing projection |
| PUT | `/customers/{id}` | `customers:write` | Allow | Allow | Deny | customers:write excludes CASHIER |
| POST | `/customers/{id}/deactivate` | `customers:write` | Allow | Allow | Deny | customers:write excludes CASHIER |

### 4.3 Expenses, warranty and procurement

| Method | Path | Required capability/mode | ADMIN | MANAGER | CASHIER | Additional rule |
|---|---|---|---|---|---|---|
| GET | `/expenses` | `expenses:read` | Allow | Allow | Deny | Posting/immutability rules |
| POST | `/expenses` | `expenses:write` | Allow | Allow | Deny | Posting/immutability rules |
| GET | `/expenses/{id}` | `expenses:read` | Allow | Allow | Deny | Posting/immutability rules |
| POST | `/expenses/{id}/post` | `expenses:post` | Allow | Allow | Deny | Posting/immutability rules |
| GET | `/warranties` | `warranties:read` | Allow | Allow | Scoped | Safe warranty projection |
| POST | `/warranties` | `warranties:write` | Allow | Allow | Deny | Preserve and audit history |
| GET | `/warranties/{id}` | `warranties:read` | Allow | Allow | Scoped | Safe warranty projection |
| PUT | `/warranties/{id}` | `warranties:write` | Allow | Allow | Deny | Preserve and audit history |
| POST | `/warranties/{id}/deactivate` | `warranties:write` | Allow | Allow | Deny | Preserve and audit history |
| GET | `/purchases` | `purchases:read` | Allow | Allow | Deny | Posting/immutability rules |
| POST | `/purchases` | `purchases:write` | Allow | Allow | Deny | Posting/immutability rules |
| GET | `/purchases/{id}` | `purchases:read` | Allow | Allow | Deny | Posting/immutability rules |
| POST | `/purchases/{id}/post` | `purchases:post` | Allow | Allow | Deny | Posting/immutability rules |

### 4.4 Sales, payments and returns

| Method | Path | Required capability/mode | ADMIN | MANAGER | CASHIER | Additional rule |
|---|---|---|---|---|---|---|
| GET | `/sales` | `sales:read` | Allow | Allow | Scoped | Own-sale scope; safe projection |
| GET | `/sales/{id}` | `sales:read` | Allow | Allow | Scoped | Own-sale scope; safe projection |
| GET | `/payments` | `payments:read` | Allow | Allow | Scoped | Own receipt scope |
| POST | `/payments` | `payments:collect (sale receipt); payments:write (other permitted flow)` | Allow | Allow | Scoped | CASHIER collect only, every allocation to own sale |
| GET | `/payments/{id}` | `payments:read` | Allow | Allow | Scoped | Own receipt scope |
| POST | `/payments/{id}/reverse` | `payments:reverse` | Allow | Allow | Deny | Reason, original-payment validation and audit required |
| GET | `/sales-returns` | `sales-returns:read` | Allow | Allow | Deny | Posting/immutability rules |
| POST | `/sales-returns` | `sales-returns:write` | Allow | Allow | Deny | Posting/immutability rules |
| GET | `/sales-returns/{id}` | `sales-returns:read` | Allow | Allow | Deny | Posting/immutability rules |
| POST | `/sales-returns/{id}/post` | `sales-returns:post` | Allow | Allow | Deny | Posting/immutability rules |
| GET | `/purchase-returns` | `purchase-returns:read` | Allow | Allow | Deny | Posting/immutability rules |
| POST | `/purchase-returns` | `purchase-returns:write` | Allow | Allow | Deny | Posting/immutability rules |
| GET | `/purchase-returns/{id}` | `purchase-returns:read` | Allow | Allow | Deny | Posting/immutability rules |
| POST | `/purchase-returns/{id}/post` | `purchase-returns:post` | Allow | Allow | Deny | Posting/immutability rules |

### 4.5 Authentication

| Method | Path | Required capability/mode | ADMIN | MANAGER | CASHIER | Additional rule |
|---|---|---|---|---|---|---|
| GET | `/auth/csrf` | `PUBLIC` | Allow | Allow | Allow | CSRF-only context; no authentication or business grant |
| POST | `/auth/login` | `PUBLIC` | PUBLIC | PUBLIC | PUBLIC | CSRF/origin controls; active account; credential verification |
| POST | `/auth/refresh` | `SESSION` | SESSION | SESSION | SESSION | Refresh cookie plus CSRF; current session only |
| POST | `/auth/logout` | `SESSION` | SESSION | SESSION | SESSION | CSRF/origin; revoke known cookie family and clean up even if cookie is absent/invalid |
| POST | `/auth/logout-all` | `AUTHENTICATED` | Self | Self | Self | Revoke all own sessions; cannot target another user |
| GET | `/auth/me` | `AUTHENTICATED` | Self | Self | Self | Bearer credential; self only |
| POST | `/auth/change-password` | `AUTHENTICATED` | Self | Self | Self | Current password; policy validation; revoke all own sessions |

### 4.6 POS, inventory and supplementary operations

| Method | Path | Required capability/mode | ADMIN | MANAGER | CASHIER | Additional rule |
|---|---|---|---|---|---|---|
| POST | `/billing/checkout` | `billing:post` | Allow | Allow | Scoped | Configured prices/offers; validate every embedded action |
| POST | `/billing/preview` | `billing:read` | Allow | Allow | Scoped | Configured prices/offers; validate every embedded action |
| GET | `/sales/{id}/invoice` | `sales:read` | Allow | Allow | Scoped | Own-sale scope; safe projection |
| GET | `/inventory/balances` | `inventory:read` | Allow | Allow | Scoped | Quantity-only cashier projection |
| GET | `/inventory/movements` | `inventory:read` | Allow | Allow | Scoped | Quantity-only cashier projection |
| POST | `/inventory/adjustments` | `inventory:adjust` | Allow | Allow | Deny | Reason, ledger posting and audit; no negative stock |
| GET | `/products/{id}/selling-details` | `products:read` | Allow | Allow | Scoped | Safe current-price projection; Cashier requires active product/references |
| PUT | `/products/{id}/prices` | `products:write` | Allow | Allow | Deny | Explicit Admin/Manager role; If-Match, active references, reason, immutable revision and audit |
| GET | `/products/{id}/prices/history` | `products:write` | Allow | Allow | Deny | Explicit Admin/Manager role; bounded revision history; inactive product permitted |
| GET | `/products/{id}/barcodes` | `products:read` | Allow | Allow | Scoped | Cashier active-only before count/page; active=false denied |
| POST | `/products/{id}/barcodes` | `products:write` | Allow | Allow | Deny | Explicit Admin/Manager role; If-Match, active references, permanent global uniqueness |
| POST | `/products/{id}/barcodes/{barcodeId}/deactivate` | `products:write` | Allow | Allow | Deny | Explicit Admin/Manager role; If-Match, reason; same-product allocation; inactive product cleanup permitted |
| GET | `/barcodes/lookup` | `products:read` | Scoped | Scoped | Scoped | Exact identifier; active barcode/product/references required for every role |
| POST | `/warranties/{id}/claims` | `warranties:write` | Allow | Allow | Deny | Preserve and audit history |
| GET | `/dashboard` | `dashboard:read` | Allow | Allow | Scoped | Role-specific aggregate projection; no manager/cashier profit |

### 4.7 Reports, settings and audit

| Method | Path | Required capability/mode | ADMIN | MANAGER | CASHIER | Additional rule |
|---|---|---|---|---|---|---|
| GET | `/reports/sales` | `reports:read` | Allow | Allow | Deny | Operational report/export scope |
| GET | `/reports/purchases` | `reports:read` | Allow | Allow | Deny | Operational report/export scope |
| GET | `/reports/stock` | `reports:read` | Allow | Allow | Deny | Operational report/export scope |
| GET | `/reports/outstanding` | `reports:read` | Allow | Allow | Deny | Operational report/export scope |
| GET | `/reports/expenses` | `reports:read` | Allow | Allow | Deny | Operational report/export scope |
| GET | `/reports/profit` | `reports:read AND reports:profit` | Allow | Deny | Deny | ADMIN-only compiled profit and margin |
| GET | `/settings` | `settings:read` | Allow | Deny | Deny | Allowlisted non-secret configuration; changes audited |
| PUT | `/settings` | `settings:write` | Allow | Deny | Deny | Allowlisted non-secret configuration; changes audited |
| GET | `/audit-logs` | `audit:read` | Allow | Deny | Deny | Sanitized read only; no update/delete API |

## 5. Sensitive grants and operations without current endpoints

| Capability or operation | ADMIN | MANAGER | CASHIER | Boundary |
|---|---|---|---|---|
| `costs:read` | Allow | Allow | Deny | Operational purchase/inventory cost fields; never implies profit-report access |
| `sales:cost:read` | Allow | Deny | Deny | Historical sale issue cost; additionally requires the sale read capability and scope |
| `reports:profit` | Allow | Deny | Deny | Requires `reports:read`; applies to every profit/margin chart and export |
| `backups:manage` | Allow | Deny | Deny | Supervised backup operation and sanitized history; no raw credentials or public download link |
| `backups:restore` | Allow | Deny | Deny | Controlled maintenance procedure with fresh identity verification and restore audit |
| User security reset/recovery | Allow through controlled procedure | Deny | Deny | Identity verification, no password disclosure, revoke sessions; recovery contract still required |
| Financial record deletion | Deny | Deny | Deny | Posted records use authorized returns/reversals |
| Audit update/delete through application | Deny | Deny | Deny | Retention/archiving is a separately controlled operational process |
| Discretionary price/discount override | Disabled | Disabled | Disabled | Define limits, reason and approval contract before enabling |
| Custom roles or multiple active roles | Disabled | Disabled | Disabled | No implied grant from the logical many-to-many tables |
| Disconnected browser authorization | Disabled | Disabled | Disabled | Local-server LAN operation still uses normal online checks |

These sensitive names are design requirements for permission seeds and field checks. They do not imply that backup, recovery or additional report endpoints exist. Scheduled backup jobs use a separate least-privilege machine identity, not an ADMIN browser token. The initial cashier projection can receive safe display configuration through its own DTO or invoice response; access to the entire `/settings` object is not a workaround for printer or language needs.

The implemented CSRF bootstrap route is included in the API contract and inventory. It obtains anti-CSRF state only; it does not authenticate a user or grant business capabilities. Any future exact-invoice collection/reprint lookup must have a distinct permission, bounded exact lookup, a minimal projection and tests before it can broaden cashier access to another user's sale.

## 6. Planned administrative changes and privilege boundaries

ADMIN may create users, change one assigned seeded role and deactivate users after validating the actor's current authority. Prevent removal, demotion or deactivation of the last active ADMIN. Concurrent administrative requests must serialize this invariant, not each independently count administrators and then both proceed. Audit actor, target and sanitized changed fields; revoke affected sessions through the security design's user/session locking policy.

A generic `UserInput` must not permit arbitrary persistence-field binding. Define separate validated requests for creation, profile update, activation/deactivation, role assignment and credential reset as appropriate. A client cannot set `passwordHash`, lockout counters, security version, session records or raw permission lists. Self-service `/auth/me` and password change operate on the principal only. Role-definition writes remain disabled even for ADMIN until a supported custom-role workflow is expressly designed; no change to static permission seeds is possible through a generic JSON role object.

A supervisor authorization, when later introduced for discounts or refunds, must identify and authenticate the approving supervisor and record approval against the exact operation. A request flag such as `approved=true`, a manager's numeric ID or a front-end route check is never approval.

## 7. Contract and migration work required before enforcement

1. Replace `POST /customers`'s broad `customers:write` with `customers:create`; retain `customers:write` for update/deactivate. Give cashiers only the create grant.
2. Refine `POST /payments` into a discriminated, validated sale-receipt versus other-payment contract, with the capability selection above. Fix the current `PaymentInput` required-field placeholder so supplier identity is not mandatory for customer receipts. Test direction, party, target type and nested checkout payments.
3. Add `reports:profit` to the profit endpoint and all derived profit views. Add explicit safe response DTOs for each role, cost-bearing read and dashboard/report response. Generic `Object` schemas must not become unfiltered entity serialization.
4. Add immutable, server-set, non-null `created_by` to sales and payments and suitable `(shop_id, created_by, date)` query indexes. The current generic nullable audit-field convention is insufficient for ownership enforcement. Legacy/unknown creators, if data later exists, are denied cashier ownership until an audited backfill identifies them.
5. Extend idempotency records with initiating user identity and enforce same-actor replay before response reconstruction. Do not change actor identity on retries or allow actor-supplied idempotency ownership.
6. The current seeds enforce explicit role grants and a single assignment; session/security-version checks are implemented. Extend those controls with tested last-admin protection and session revocation before enabling user/role administration.
7. Role mutations remain disabled and the CSRF bootstrap contract is implemented. Finalize the pending recovery/backup/override workflows before enabling them. Do not expose generic routes for functionality that has no validated request schema or policy.
8. Generate authorization tests from this inventory: unauthenticated, each role, alternate user, alternate shop, nested forbidden fields, disallowed sort/filter, aggregate/export/print leakage, stale privileges and replay after revocation. The [security checklist](SECURITY_CHECKLIST.md) records the acceptance evidence required.

Once implemented, maintain this matrix, API annotations, permission seeds and authorization tests together. Newly added operations, scopes or fields are denied until explicitly mapped; changing a menu item alone never changes authority.
