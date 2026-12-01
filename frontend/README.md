# ElectroMart frontend

Supplier directory at `/suppliers` offers search/status, create/edit/deactivate for authorised Admin/Manager. Cashier access is denied; purchase invoices/payables are planned. See [SUPPLIERS](../docs/SUPPLIERS.md).

Physical-count Inventory is available at `/inventory`. Admin/Manager may post counted stock quantities; Cashiers may read active stock and movements without reasons. This does not implement purchases or billing. See [Inventory](../docs/INVENTORY.md).

Angular 21 standalone application with Angular Material, reactive forms, lazy routes and signal-based authentication. This milestone provides the sign-in screen, the authenticated account workspace, password change and catalogue screens for products, categories, brands, units and tax rates. Selling-details screens add retail/wholesale prices, price history and barcode assignment/generation/deactivation; barcode lookup accepts typed or keyboard-scanner input. Additional unit conversions, inventory, billing, label printing and reporting remain planned; the workspace does not display invented shop totals.

## Run on Windows after the authentication smoke test passes

The existing Admin and database setup are reused. Before starting this version for the first time, apply V4 and run the pricing grants in [the existing-catalogue upgrade guide](../docs/DEVELOPMENT_SETUP.md#continue-after-the-catalogue-is-already-working). Do not run first-Admin bootstrap again. The commands below are the regular startup steps after that one-time upgrade.

Stop the running backend with **Ctrl+C** in its PowerShell window. From the repository root, pull the update:

```powershell
git pull --ff-only origin main
```

In the backend window:

```powershell
Set-Location 'C:\Users\raviv\Desktop\ElectroMart\ElectroMart\backend'
.\scripts\start-local.ps1 -BrowserOrigin 'http://localhost:4200'
```

Enter the existing `electromart_app` and `electromart_migrator` database passwords at the masked prompts. Keep the backend running. Its bind address remains `127.0.0.1:8080`; the parameter sets the trusted browser origin.

In a second PowerShell window:

```powershell
Set-Location 'C:\Users\raviv\Desktop\ElectroMart\ElectroMart\frontend'
npm.cmd ci
npm.cmd start
```

Open **http://localhost:4200** in an up-to-date Edge, Chrome or Firefox. Sign in with the existing **ElectroMart application username/password**, not either MySQL account. The account name, role, shop ID and permissions come from `/api/v1/auth/me`. The API does not currently return a shop name or address, so the frontend does not invent those values.

The project-local CLI is selected by npm scripts. Reinstalling or upgrading the global Angular CLI is unnecessary. The lockfile is compatible with the verified Node.js 24.11.0/npm 11.6.1 installation. Use `npm ci` after changes to `package-lock.json`; use `npm start` on later launches when dependencies are already installed.

To run the PowerShell backend smoke test while this browser origin is configured:

```powershell
.\scripts\test-auth-local.ps1 -BrowserOrigin 'http://localhost:4200'
```

Without `-BrowserOrigin`, both backend scripts retain their earlier `http://localhost:8080` default.

## What the browser implements

| Area | Behavior |
|---|---|
| Login | CSRF bootstrap, password login, then a live account request; no registration or public reset endpoint |
| Page reload | A single serialized refresh restores in-memory credentials, then loads the current account |
| Account | Server-derived identity and permission summary; password change, current-browser logout and all-session logout |
| Password change | Current/new/confirmation inputs, Unicode character and UTF-8 byte validation; the server enforces policy and revokes sessions |
| Forced password change | Restricted account navigates to password change; an expired/reloaded restricted session is cleaned up before a fresh password login |
| Multiple tabs | Web Locks serialize auth-cookie operations; BroadcastChannel signals logout/account changes without carrying tokens or credentials |
| Expired access | Only eligible GET/HEAD requests can refresh and retry once; writes are never automatically replayed |
| Unavailable server | Clear recovery messages; no automatic retry loop or claim that an unconfirmed logout revoked the server session |
| Catalogue lists | Products, categories, brands, units and tax rates with search, bounded pagination and active/inactive filters where permitted |
| Catalogue writes | Admin/Manager create/edit/deactivate; version preconditions prevent stale overwrites; unknown network outcomes require checking the list before retrying |
| Cashier catalogue | Active records, product details, current prices and active barcode lookup; the server independently enforces scope and permissions |
| Selling prices | Exact decimal strings, optional wholesale tier, explicit tax basis, reason and Admin/Manager revision history |
| Barcodes | Manual identifiers or generated internal codes, soft deactivation and exact active lookup; leading zeros and letter case preserved |

Access and CSRF values remain in JavaScript memory. The refresh credential is a server-managed HttpOnly cookie. The app does not use localStorage, sessionStorage, IndexedDB, service workers, saved auth state, third-party scripts, remote fonts or analytics. Login passwords clear after every submission; password-change fields clear after success or when leaving the form. An unsuccessful password change keeps the values only in that live form for correction. Passwords are never normalized or trimmed.

The first release of this browser client requires secure-context **Web Locks and BroadcastChannel** support. HTTP localhost is allowed by supported browsers; production requires HTTPS. If coordination is unavailable, the app explains the limitation and blocks authentication instead of risking concurrent rotation. This is stricter than the optional single-tab fallback in the target security design.

An unconfirmed cookie request requires explicit sign-out cleanup before another login/refresh in the active client. A `403 CSRF_INVALID` is different: the backend rejects it before side effects, so the client bootstraps CSRF and retries that operation once. A network failure is never automatically treated as this safe-retry case. After an interrupted request, finish cleanup when the server is reachable before continuing.

## Source map

| Path | Responsibility |
|---|---|
| `src/app/core/auth/auth.service.ts` | In-memory state, auth endpoints, restoration, generation checks and safe errors |
| `src/app/core/auth/auth-coordinator.ts` | Cross-tab browser lock and credential-free events |
| `src/app/core/auth/auth.interceptor.ts` | Same-origin `/api/v1/` bearer boundary and bounded read retry |
| `src/app/core/auth/auth.guards.ts` | Navigation guards; backend authorization remains authoritative |
| `src/app/features/auth/` | Login, password change and password-form validation |
| `src/app/features/account/` | Authenticated account workspace and catalogue entry point |
| `src/app/features/catalog/` | Catalogue API, validation, searchable reference pickers, lists, details and edit forms |
| `src/app/features/trade/` | Selling details, price revisions, barcode lifecycle, lookup and lossless DTO validation |
| `src/app/app.routes.ts` | Lazy routes and authenticated/forced-password navigation |
| `proxy.conf.json` | Development `/api/**` forwarding to loopback Spring Boot |
| `e2e/` | Isolated browser edge cases and a separate real-backend smoke test |

See [implemented authentication](../docs/AUTHENTICATION.md) for server components, credentials, cookies and request flow.

## Verification

```powershell
npm.cmd test
npm.cmd run build
npm.cmd run typecheck:e2e
npm.cmd exec playwright install chromium
npm.cmd run e2e
```

Unit tests exercise auth state transitions, credential boundaries, password validation and catalogue/trade contracts and validation. The default Playwright suite uses isolated API fixtures to exercise browser error paths; it is not evidence of a real database operation. Frontend CI additionally starts the packaged Spring backend with MySQL 8.0.40, creates a disposable Admin via the maintenance command, and checks real browser login, reload restoration, cross-tab logout, rejection of the old bearer token and catalogue writes, price history and barcode lifecycle/readback through the UI. No real shop database or credentials are used by CI. Auth tracing, videos and automatic failure screenshots are disabled because captured requests could contain credentials. Separate fixture-only visual checks capture blank login forms, a disposable account screen and catalogue and trade views at desktop/mobile sizes; these credential-free previews are kept for three days.

For a deliberately provisioned disposable integration environment, the real browser project requires `ELECTROMART_E2E_REAL=1`, `ELECTROMART_E2E_USERNAME` and `ELECTROMART_E2E_PASSWORD`, with the backend allowing origin 4200. Do not point it at a live shop or put passwords in terminal command history. CI supplies inert fixture values separately from runtime deployment configuration.

Production builds emit hashed assets under `dist/electromart/browser`; they contain no server credential or private key. Deployment, a trusted same-origin HTTPS reverse proxy, final CSP/header verification, authorization for remaining business modules and live-shop acceptance remain separate work.

## Dependency status

Versions and lockfile were resolved on 30 November 2026. Angular 21 is selected to support the verified Node 24.11 environment; Angular 22 requires a newer Node 24 release. Framework 21.2.26, Material/CDK 21.2.14, CLI/build 21.2.31 and TypeScript 5.9.3 are pinned. [Angular's compatibility table](https://angular.dev/reference/versions) documents the supported version ranges.

The initial dependency audit reports **zero production-package advisories** and **zero high/critical advisories overall**. It also reports sixteen moderate development dependency entries stemming from [minimatch glob-pattern amplification](https://github.com/advisories/GHSA-g3hv-75wg-m249) in the Angular 21 CLI dependency chain. They are build-tool findings, not bundled application dependencies. The advertised fix requires a major CLI/toolchain upgrade; no unverified cross-major override is applied. Recheck and resolve this tooling advisory during the planned Node/Angular upgrade. CI blocks high/critical findings and records the full audit output; a passing build does not mean that all release-security controls are accepted.
