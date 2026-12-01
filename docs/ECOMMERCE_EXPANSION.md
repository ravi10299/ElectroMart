# ElectroMart E-commerce expansion — Phase 1 implementation plan

Status: **Proposed / not yet implemented**  
Reviewed against the `main` codebase on 1 December 2026.  
Scope: extend the **existing electrical-shop management system** into a public electronics storefront and a customer checkout experience **without replacing** the staff POS/admin application.

## 1. Codebase baseline (verified in repository)

- **Backend:** Java 21, Spring Boot 4.2, modular monolith, MySQL, Flyway V1–V6, Spring Security and JDBC services.
- **Frontend:** Angular 21, Angular Material, standalone/lazy features, signal-backed staff authentication.
- **Implemented:** first-Admin bootstrap, staff auth (CSRF/login/refresh/logout/me/logout-all/change-password), catalogue masters/products, retail/wholesale price revisions and barcodes, physical-count inventory, and a supplier directory.
- **Not implemented:** public customer registration/login, public storefront/product images and descriptions, wishlist, cart, checkout, order posting, payment integration, delivery tracking and e-commerce analytics.
- **Do not equate a design-only endpoint with working code.** Earlier HLD/LLD/SRS and some module READMEs describe target behavior or older snapshots; the compiled routes, Flyway migrations and module-specific docs are authoritative.

Existing security and data constraints to preserve:

1. `SecurityConfig` denies unlisted routes (`anyRequest().denyAll()`). `CatalogRoutes` enumerates current staff catalogue, inventory and supplier permissions. Do **not** make `/api/v1/**` public.
2. `JdbcAuthService` currently accepts only `ADMIN`, `MANAGER`, `CASHIER`, while Flyway V1 `roles` has a matching CHECK constraint. Staff JWTs include a shop/session identity, and every protected request re-checks MySQL session and role/permissions. Never register customers through the existing staff bootstrap/login path without an explicit security redesign.
3. Existing prices are append-only `product_prices` revisions, scoped by `shop_id` and base `product_unit_id`. **Current retail price** is the latest eligible revision for that shop/product unit. Wholesale prices, price-change reasons, authors and internal revisions must never appear in public responses.
4. `stock_balances` is shop-scoped. **No balance record means “not yet counted,” not zero stock.** Physical-count adjustments are **not** order fulfillment/sales inventory posting.
5. Existing product IDs and versions are lossless decimal strings in API JSON; money should remain decimal strings, never JavaScript floating-point arithmetic for totals.
6. Existing migrations V1–V6 must remain unchanged. Introduce only forward Flyway migrations (starting at V7) with matching database grants and tests.
7. The single-shop invariant is currently enforced in staff authentication. Storefront endpoints must resolve the configured shop on the server, not accept caller-supplied shop IDs.
8. The Angular `AuthService` starts staff refresh during root application initialization and `/` currently redirects to `/account`. A guest homepage requires explicit routing/state updates, without exposing staff cookies or sending staff bearer credentials to the public API.

## 2. Product boundaries

**Staff management (already exists):** `/login`, `/account`, `/catalog/**`, `/inventory`, `/suppliers`, plus future `/admin/**`. Preserve existing privileges and staff-session lifecycle.

**Public storefront (new):** homepage `/`, browse `/products`, `/categories/:slug`, product detail `/products/:slug`, search, deals and informational pages. Guest catalog browsing uses only explicitly public **GET** endpoints.

**Customer account (new):** registration, authentication, addresses, wishlist, cart, orders and profile. Customer identity must have no route to `ADMIN`/`MANAGER`/`CASHIER` permissions, catalog writes, stock adjustments, supplier contacts or internal reporting.

**Checkout (later):** calculate prices/tax/shipping server-side, atomically reserve or decrement stock, persist immutable order-price/tax snapshots, create verified payment attempts, release failed reservations, and protect writes with idempotency keys.

## 3. Architecture decisions

- Keep a **modular monolith**, current Maven/Angular projects, one MySQL store per initial deployment, existing `/api/v1` envelope conventions and same-origin HTTPS production deployment.
- Build a separate `storefront` read model/service/controller. Never return `CatalogModels.Product` wholesale to public callers: create explicit public DTOs and SQL projections.
- For the **first public slice**, show only published, active products with active category and valid listing data. Show a clear unavailable state when retail price is not configured or stock is unknown. Do **not** enable checkout until sale/stock posting is implemented.
- **Customer identity design decision before registration:** prefer a separate customer auth boundary/credential namespace (distinct cookie names/paths and JWT audience or token kind) rather than quietly adding `CUSTOMER` to staff `roles`. Record a separate ADR and threat-model both approaches before implementing. Reuse tested cryptographic/password primitives where appropriate, but do not reuse staff authorization or mix session families.
- Angular public pages should not require a staff session. Exclude public storefront GETs from staff bearer attachment; maintain current staff `Authorization` behavior for management APIs. Avoid automatic refresh/retry loops for guest navigation.
- Images must have a storage and validation policy: controlled uploaded assets or approved object storage, type/size validation, generated safe names, alt text, image ordering and explicit primary image. Avoid trusting arbitrary image URLs from customers.
- Product publication is a **deliberate admin action**; do not automatically publish every internal POS product or import seed data. Missing images/prices/categories should produce safe UI empty/unavailable states, not fabricated offers.

## 4. Proposed public API contract (not registered routes yet)

| Method | Route | Response | Exposure |
|---|---|---|---|
| GET | `/api/v1/storefront/categories` | Active categories with published product counts | Public |
| GET | `/api/v1/storefront/products` | Paged published cards: ID, slug, name, category, brand, primary image, retail price (nullable), availability | Public |
| GET | `/api/v1/storefront/products/{slug}` | Published product detail, validated images, specification summary, retail price and availability | Public |
| GET | `/api/v1/storefront/deals` | Only active approved offers; empty list until promotions exist | Public |

Proposed query contract for listing: `page`, bounded `size`, `q`, `category`, `brand`, `minPrice`, `maxPrice`, and allowlisted `sort`. No arbitrary SQL sort expressions. Reject unknown parameters. Use indexed predicates and a stable tie-breaker.

Return the existing `{ success, message, data, timestamp }` envelope. Return numeric IDs and INR decimal money as **strings**, use bounded pages and document an explicit `availability` enum. Do not leak costs, wholesale tiers, profit, unpublished SKUs, actors, stock movement details or audit history.

Public eligibility should require: active product + active category/brand (where present) + explicit published listing. For public purchase eligibility also require configured retail pricing, lawful tax treatment and separately verified available-to-sell quantity. Until this is built, the UI must not advertise working purchase actions.

## 5. Proposed additive data model (names/constraints subject to V7 review)

**First vertical slice — storefront metadata/media:**

- `storefront_listings`: `id`, `shop_id` FK, `product_id` FK, unique `(shop_id, product_id)`, unique shop-scoped `slug`, `published`, `short_description`, `description`, `featured`, optimistic `version`, created/updated actor and timestamp. Defaults to **unpublished**.
- `product_images`: `id`, `product_id` FK, `storage_key` (no embedded secrets), `alt_text`, `position`, `is_primary`, `active`, timestamps. Ensure one logical primary image per product through transaction enforcement and a migration-compatible uniqueness strategy. Define a bounded image count and safe file handling.

**Future customer and checkout slices (not in V7):**

- `customer_accounts` and customer-specific sessions/refresh-token tables (pending identity ADR); `customer_addresses` scoped to account.
- `carts`, `cart_items`, `wishlists`; unique `(customer_id, product_id)` semantics as appropriate; never trust client prices.
- `orders`, `order_items`, `order_addresses`, `order_status_history`, `stock_reservations`, `payments` and `payment_events`. Immutable order item price/tax snapshots, auditable state transitions, unique idempotency keys and authenticated ownership checks are mandatory.

Do not create all tables at once. Each migration must be accompanied by its service, narrow grants, tests and documented upgrade path.

## 6. Angular page/feature plan

```text
src/app/
  features/
    storefront/
      home/
      product-list/
      product-detail/
      components/    # header, navigation, category tile, product card, footer
      storefront-api.service.ts
      storefront.models.ts
    customer/         # later: registration, account, addresses, orders
    cart/             # later
    wishlist/         # later
    checkout/         # later
  core/auth/           # current staff auth preserved; no guest coupling
```

Homepage sections: brand header, product search, category navigation, hero, shop by category, featured products, offers (only real data), trust/returns information, and footer. Mobile-first responsive design, keyboard navigation, descriptive images, loading/empty/error states, and no fake ratings/reviews or hardcoded prices. A working `Shop Now` button must navigate to implemented routes; otherwise hide/disable with an accurate label.

Routing proposal: `/` is public home; keep existing `/login`, `/account`, `/catalog/**`, `/inventory`, `/suppliers` behavior intact. Avoid redirecting guests to staff login while they browse.

## 7. Incremental execution order and acceptance gates

### Slice 1 — Foundation review (this document)
- [x] Inventory existing auth, catalogue, pricing, stock and supplier boundaries.
- [x] Identify staff-role CHECK, auth allowlist, Angular guest-routing and price/stock publication constraints.
- [ ] Review and accept customer-identity architecture (ADR before customer registration).

### Slice 2 — Publishable product foundation
- [ ] Implement Flyway V7 for published listing metadata and product images with **no default published rows**.
- [ ] Introduce exact admin-only CRUD/activation routes and transaction-scoped authorization, audit, optimistic version checks and narrow runtime SQL grants.
- [ ] Integration tests for unauthorized publication, stale version, inactive product/dependencies and missing media.

### Slice 3 — Public read-only catalog
- [ ] Add explicit GET-only `/api/v1/storefront/**` allowlist and dedicated DTOs.
- [ ] Implement filtering/paging/search, current retail-only INR price resolution, proper unknown-stock semantics and publication checks.
- [ ] Security tests: anonymous access allowed; management routes still 401/403; POST/PUT/DELETE storefront routes denied; no internal fields leaked.
- [ ] Verify unknown/stale bearer handling and Angular interceptor behavior for public requests.

### Slice 4 — Customer-facing UI
- [ ] Replace root redirect with a responsive public Angular homepage; preserve staff routes and bootstrap behavior.
- [ ] Connect categories, product cards, search and details to real public API; good empty/error/loading states.
- [ ] Angular unit/E2E tests for guest browsing, filters, mobile navigation, accessibility and staff route isolation.

### Slice 5 — Identity, cart and checkout (separate PRs)
- [ ] Customer identity ADR + public registration, verified customer sessions and ownership tests.
- [ ] Cart/wishlist with validated product references; canonical price on server.
- [ ] Checkout/order state machine with transactional stock protection and idempotency.
- [ ] Payment gateway with server-side signature/webhook validation and reconciliation; never store raw card data.
- [ ] Invoice, notifications, fulfilment/tracking, refunds and admin analytics only after orders have authoritative source data.

## 8. Commands and quality bar

Backend: `cd backend && mvn clean verify` (run optional disposable-MySQL `mysql-it` profile when adding migrations/business transactions).

Frontend: `cd frontend && npm ci && npm test && npm run build` plus existing Playwright fixture and real-backend projects for relevant features.

Every code slice should:
1. Keep existing V1–V6 migrations untouched and all staff auth/catalogue/stock/supplier tests passing.
2. Include a migration + minimal grants + rollback/restore instructions if schema changes.
3. Protect new writes against cross-account/shop access, stale versions, duplicate retries and partial commits.
4. Add tests for **deny by default**, public-data projections and boundary cases.
5. Record what is **implemented vs planned** in docs/OpenAPI/README rather than advertising future features as available.

## 9. Next concrete task

Begin **Slice 2 (publishable product foundation)** with a small, separately reviewable implementation: V7 schema, staff-only listing/image metadata APIs, explicit permission checks and MySQL integration tests. Public browsing/Angular can follow once publication and image contracts have an authoritative persistence layer.
