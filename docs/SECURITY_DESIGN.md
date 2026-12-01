# ElectroMart Security Design

Version 1.0 | Approved security baseline | 29 November 2026

**Status: authentication, catalogue and trade authorization implemented; full security acceptance incomplete.** [Implemented authentication](AUTHENTICATION.md) explains the actual first-Admin command, password policy, login/CSRF, RS256 access tokens, refresh rotation, current-session checks, revocation and Angular coordination. [Catalogue authorization](CATALOGUE.md) adds exact permission-checked routes, fresh in-transaction identity checks, active-only Cashier queries, a shared write fence, strong version preconditions and atomic audit. [Pricing/barcode authorization](PRICING_AND_BARCODES.md) reuses the product permission/version boundary, keeps all read projections under a shared catalogue fence, and requires Admin/Manager for price history and mutations. Authorization for remaining business modules and operational controls remains work. [Development setup](DEVELOPMENT_SETUP.md) separates loopback development from the eventual HTTPS deployment. Read with [SRS](SRS.md), [HLD](HLD.md), [LLD](LLD.md), [database design](DATABASE_DESIGN.md), [API design](API_DESIGN.md), [RBAC matrix](RBAC_MATRIX.md) and [implementation checklist](SECURITY_CHECKLIST.md).

This is the security document previously called `SECURITY.md` in HLD/LLD. It resolves their open token, session and permission decisions. The earlier API/OpenAPI and 41-table database drafts still require the changes listed in section 13; this document and the RBAC matrix are the target policy when those drafts differ.

## 1. Scope and trust boundaries

The initial installation is one shop, one local application server and one authoritative MySQL database. Angular and `/api/v1` are served through the same HTTPS origin. Internet loss may interrupt cloud backup delivery; it must not disable authentication or change local permissions. A server, database or LAN outage prevents normal POS use. Disconnected browser authorization, queued sales and multi-branch synchronization require a separate design.

Protect staff credentials, customer/supplier information, stock, financial records, administrative settings and recovery material. Treat the browser, request identifiers, supplied totals, claimed roles and network clients as untrusted. Spring services enforce identity, permissions, shop scope, record ownership and business invariants. Authentication does not grant permission to every record. The reverse proxy, application host and database host require operating-system access controls; JWTs cannot protect a fully compromised server or an unattended unlocked cashier terminal.

## 2. Selected settings

These are ElectroMart decisions, not claims of certification or universal standard defaults. Supported framework versions and concrete configuration APIs will be selected during setup.

| Control | Baseline |
|---|---|
| Access token | RS256-signed JWT; nominal lifetime at most 15 minutes from issuance; bounded clock tolerance in section 5 |
| Signing key | Server-generated RSA, 3072 bits; private key outside Git and database |
| Refresh credential | Opaque value from 32 cryptographically random bytes, base64url without padding |
| Session lifetime | Absolute 7 days from successful password login; rotation does not extend it |
| Rotation and reuse | Every successful refresh consumes its predecessor; reuse revokes the entire session/family |
| Password storage | Spring `PasswordEncoder`, BCrypt strength 12, encoder-generated salt |
| Password bounds | At least 12 Unicode code points; at most 72 UTF-8 bytes; never silently truncate |
| Account lock | 5 failed password checks within a 15-minute observation window lock login for 15 minutes |
| Browser storage | Access token and CSRF value in memory; refresh in an HttpOnly cookie |
| Refresh cookie | `refresh_token`; `HttpOnly; Secure; SameSite=Strict; Path=/api/v1/auth`; no `Domain` |
| CSRF | Server synchronizer token; separate CSRF-only servlet session, 30-minute idle expiry |
| Revocation | Fresh database user/session/permission checks on each protected request |
| Roles | Fixed ADMIN, MANAGER, CASHIER defaults in [RBAC_MATRIX.md](RBAC_MATRIX.md) |
| Backups | Daily; authenticated AES-256 encryption; 30-day retention; restore verification |
| Recovery objectives | RPO 24 hours and RTO 4 hours are targets to measure during recovery exercises |

## 3. Components and normal request flow

The names below describe target responsibilities. The concrete implemented backend classes and remaining frontend/operational responsibilities are mapped in [AUTHENTICATION.md](AUTHENTICATION.md).

| Component | Responsibility |
|---|---|
| Angular `AuthService` | Bootstrap CSRF, login/logout, keep access credentials in memory and coordinate refresh |
| Angular HTTP interceptor | Attach bearer credentials only to the configured API origin and `/api/v1/` path; bounded retries |
| HTTPS reverse proxy | TLS, request-size limits, trusted forwarding, headers and coarse traffic limits |
| Spring `SecurityFilterChain` | Exact public-route allowlist; CSRF/origin checks for cookie credential routes; bearer authentication elsewhere |
| `JwtDecoder` / token issuer | Library-based signing and validation against configured algorithms, keys and claims |
| Session authorization service | Check current user, session, security version, role and scope; deny unavailable/invalid state |
| `AuthService` / `PasswordEncoder` | Password checks, transactional lockout, issuance, rotation and revocation |
| Auth repositories | Persist users, permissions, refresh digests and session/family state |
| Business services and DTO mappers | Enforce action, row and field permissions, transaction invariants and safe projections |
| Audit and backup services | Sanitized events, restricted retention, encrypted recovery and monitoring |

```mermaid
sequenceDiagram
    participant A as Angular
    participant S as Spring Security
    participant B as Business service
    participant D as MySQL
    A->>S: Request with bearer access token
    S->>S: Verify signature and required claims
    S->>D: Read current user, session and permissions
    alt Invalid token or revoked session
        S-->>A: 401; no business action
    else Missing permission
        S-->>A: 403; no business action
    else Authorized identity
        S->>B: Trusted principal and shop scope
        B->>D: Check record scope and business rules
        B->>D: Commit mutation and business audit atomically
        B-->>A: Authorized response DTO
    end
```

User identity comes from the validated principal. Never use a client-supplied `createdBy`, role, owner or shop claim as authority. For an authenticated caller, return `404` for an object outside their allowed scope to avoid confirming its existence; use `403` for a forbidden operation. Authentication failures are `401`, CSRF failures `403`, throttling `429`, and an unavailable authorization store `503`. No store failure falls back to accepting a signed token alone.

## 4. Passwords, provisioning and login

### 4.1 Password handling

Accept passphrases and password-manager paste. Count the minimum by Unicode code points and enforce the maximum by UTF-8 bytes, including Hindi or other multibyte text. Do not trim, normalize, change case, log, return or silently shorten passwords. Reject embedded NUL and malformed input consistently. Apply the same byte limit before password verification. Creation and password change also reject common/compromised passwords using a maintained local denylist so the shop does not depend on internet access to log in.

Use BCrypt strength 12 with a fresh salt from the encoder. Store the complete versioned encoded hash in `users.password_hash`; never encrypt recoverable application passwords. Benchmark the chosen cost on the shop server and bound concurrent expensive checks. Do not invent a prehash scheme to bypass BCrypt's byte limit. The approved BCrypt policy is a project choice; OWASP discusses its limitations and currently prefers Argon2id for new systems. See [OWASP password storage](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html) and [Spring password storage](https://docs.spring.io/spring-security/reference/features/authentication/password-storage.html).

Create the first Admin through a one-time local maintenance command with hidden interactive password input. It runs only when no administrator exists, under a database lock, and has no public HTTP bootstrap endpoint or hardcoded default. Prevent concurrent creation and record a sanitized audit event. Do not supply passwords in shell arguments or commit seed credentials.

Admin-created staff accounts receive a temporary password through a separately controlled provisioning process and `must_change_password=true`. Such accounts may only use `/auth/me`, password change and logout/logout-all until they set their own password. Refresh and every business API are denied while this flag is true; refresh returns `403 PASSWORD_CHANGE_REQUIRED` without issuing credentials. Angular presents the change-password screen while its access token remains valid. If the page reloads or that token expires, it performs CSRF-protected logout, bootstraps CSRF again, and requests a new password login before completing the change. This clears the existing refresh cookie so the active-session login check cannot trap the user. Generic user-update DTOs cannot change password hashes or clear this flag. Forgotten-password recovery is an audited local maintenance procedure after owner verification until a dedicated recovery contract is designed; it changes the password, requires first-login change and revokes all sessions. There is no security-question or email-reset endpoint in this baseline.

### 4.2 Login and abuse handling

1. Angular obtains a CSRF token, then sends JSON username/password to `POST /api/v1/auth/login` with the CSRF header and cookies. Apply origin validation and traffic limits before expensive password work.
2. Resolve the username using the same canonicalization and database uniqueness rules as user creation. The initial migration stores lowercase ASCII usernames of 3–100 characters, starting with a letter/digit and otherwise allowing `[a-z0-9._-]`; the application lowercases with `Locale.ROOT` and rejects invalid input. Display names remain Unicode. Passwords themselves are never canonicalized. Use a bounded dummy hash check for unknown users after traffic limits, and return the same external failure message for unknown, incorrect, inactive and locked accounts.
3. Verify with `PasswordEncoder`. If verification occurs outside a transaction, lock the user and recheck the password-hash/security-version snapshot, active state and lock state before issuing credentials. A concurrent password change or deactivation must prevent issuance from stale state.
4. Under a user-row lock, update the failure window/counter or reset it after successful authentication. The fifth failed check within the current 15-minute window sets `locked_until=now+15 minutes`. An expired observation window starts a new counter. Requests during an active lock do not extend it. Lock expiry resets that window. Failed checks and their audit records must persist even though the API returns `401`.
5. On success create a session/family, one refresh-token digest and an audit event in one transaction. Commit before returning access JSON and the refresh cookie. Rotate the CSRF context as described below.

If the browser already presents an active refresh session, return `409 AUTH_SESSION_EXISTS` without creating another session: the client resumes that session or logs out before switching accounts. Expired/revoked/unknown refresh values do not establish identity and can be cleared on successful login. Concurrent login attempts from a browser are serialized with the same auth-operation coordinator used for refresh.

Account lockout blocks new password logins, not an existing authenticated session; proven compromise is handled by explicit revocation. It must not let anonymous attackers repeatedly extend a lock or invalidate an already active cashier session. Use `429` and `Retry-After` for source/global traffic limits, without revealing whether a username exists. Initial tunable limits: login 30 requests/minute/source IP; refresh 30/minute/family plus 120/minute/source; CSRF bootstrap 120/minute/source; password change 5/15 minutes/user. Bound login hashing concurrency to 4 with a small bounded queue. Validate these values against shared-LAN traffic and hardware before release. Trust forwarded IPs only from the configured proxy. Keep per-account counters durable and atomic; do not store an unbounded map of attacker-provided usernames. See [OWASP authentication](https://cheatsheetseries.owasp.org/cheatsheets/Authentication_Cheat_Sheet.html).

## 5. Access tokens and signing keys

An access JWT is a bearer credential, not encrypted storage. Use the Spring-supported JOSE implementation rather than custom cryptography. Configure a fixed `RS256` allowlist and explicit validators; do not trust the token's requested algorithm, external `jku`/`x5u` URLs or arbitrary `kid` file paths. A `kid` selects only an entry in the trusted local verification-key map. Require `typ=at+jwt` consistently in issuer and decoder.

| Claim | Required meaning/check |
|---|---|
| `iss` | Exact configured issuer, distinct per environment |
| `aud` | Exact configured API audience, e.g. `electromart-api` |
| `sub` | Immutable user ID represented as a decimal string |
| `sid` | Random session/family UUID, resolved to current server state |
| `shop_id` | Decimal string matching the session and server-authorized shop |
| `security_version` | User credential/security generation, equal to current database value |
| `iat`, `nbf`, `exp` | Valid timestamps; issue lifetime no more than 900 seconds |
| `jti` | Fresh random token identifier; never a substitute for session checking |

Set `exp=min(issued_at+15 minutes, session.expires_at)`. Reject wrong issuer/audience/type, missing claims, malformed IDs, unknown keys and unsupported algorithms. Allow at most 30 seconds of configured timestamp tolerance for JWT clock differences; the authoritative database session deadline is enforced without extending it. Keep host clocks synchronized. Permissions are loaded from current database state, not accepted from caller-controlled fields or stale JWT role lists. No password, refresh value, contact details, purchase cost or other business data belongs in a token. Rationale: [RFC 8725](https://www.rfc-editor.org/rfc/rfc8725.html) and [Spring JWT validation](https://docs.spring.io/spring-security/reference/servlet/oauth2/resource-server/jwt.html).

For planned signing-key rotation, distribute the new public key before issuing with its new `kid`; retain the previous public key only until all its access tokens expire plus the configured clock tolerance. Keep the private key readable only by the application identity in a protected external secret file/store. Key locations and identifiers may be configuration; private key content must not be in Git, images, logs or ordinary database backups. Missing required keys must stop startup. If a key is compromised, remove its trust immediately, revoke affected sessions and rotate it; normal overlap does not apply. Maintain an audited key inventory and a tested rotation procedure without copying live keys into tests.

## 6. Refresh sessions, rotation and revocation

### 6.1 Server state and transactional rotation

Use a separate authoritative `auth_sessions` row for each login, with a random UUID as its public `sid`/family identifier. The existing `refresh_tokens.family_id` refers to that row. Multiple devices have separate families. One browser profile shares its cookie/session across tabs. Persist only SHA-256 of the high-entropy opaque refresh value in `token_hash BINARY(32)`, never the raw value or a decryptable copy. Passwords still use BCrypt; these random tokens have a different threat model.

For `POST /auth/refresh`, first validate CSRF/origin and rate limits. Hash the cookie and resolve the candidate user/session; then, in a transaction, lock **user -> session -> presented token** in that order and re-read eligibility. Lock multiple sessions in stable ID order. Enforce active user, `must_change_password=false`, security generation, family expiry/revocation, token ownership, expiry and replacement state. Unknown tokens receive generic `401`. Check known predecessor reuse before the password-change restriction so a restricted account cannot suppress reuse revocation.

For a valid token, generate one successor, persist its digest, set the predecessor's `replaced_by_id` and `consumed_at`, and commit atomically. Only then send the new access token and replacement cookie. All descendants keep the original session expiry. Clamp cookie `Max-Age` to the remaining whole seconds; never reset it to 7 days on refresh. If a known consumed predecessor is presented again, revoke the entire family and record reuse. Commit that revocation before returning `401`: an exception must not roll it back. Retain consumed digests until the family's absolute expiry so replay can be recognized; purge expired token secrets by a scheduled cleanup while retaining sanitized audit events under the audit policy.

No grace window or second valid successor is allowed. Two requests with the same predecessor cannot both succeed. A lost response after successful rotation may leave the browser with an old cookie; strict reuse detection then requires a fresh login. This is an explicit availability tradeoff. Do not automatically retry a refresh after a network timeout or replay it with a business `Idempotency-Key`. Rotation and replay-response rationale is in [RFC 9700 section 4.14](https://www.rfc-editor.org/rfc/rfc9700.html#section-4.14); this application is not claiming to implement a general OAuth authorization server.

### 6.2 Revocation boundary

Every protected request checks the current user and session in MySQL, including `active`, `security_version`, `revoked_at`, `expires_at` and shop. This is deliberately stateful authorization even though the access credential is a JWT. Baseline deployments do not cache positive revocation decisions across requests.

| Event | Required outcome |
|---|---|
| Logout | Revoke the cookie's family and clear local auth/CSRF cookies and in-memory access |
| Logout all devices | Increment user security generation and revoke all their families, including current |
| Password change/reset | Verify current password for self-change; update hash, increment generation, revoke all sessions; next action is login |
| Deactivation or role reassignment | Commit change, generation increment and all-session revocation together |
| Refresh predecessor reuse | Revoke that entire family; other families require a separate incident decision |
| Family expiry | Reject access and refresh even if an access JWT otherwise passes timestamp validation |
| Database restore | Invalidate every restored session before serving traffic; see section 12 |

After committed revocation, subsequent authorization checks fail. Requests already authorized may have progressed. For mutating business operations, repeat user/session/permission checks in the transaction and hold compatible shared user/session locks until commit; security mutations take exclusive locks in the same order. Thus an already-started write either completes before revocation commits or observes revoked state. Keep transactions short and external effects after commit. Test the locking behavior on MySQL; do not promise cancellation of an already-issued print job or read response.

`POST /auth/logout` requires CSRF/origin but must remain usable with expired access and with an absent, expired or already-revoked refresh cookie. It returns the same `200` cleanup response when no active family can be found. A known consumed cookie still identifies its family for revocation. No target user/session ID from the request body is accepted. Logout-all and password change use the bearer identity only; their successful responses also expire both auth/CSRF cookies, invalidate the CSRF context, clear in-memory state and broadcast the local logout event. A successful password change clears `must_change_password` in the same transaction. On connectivity failure the UI clears its in-memory token but reports that server logout is unconfirmed; it cannot erase an HttpOnly cookie or promise revocation without contacting the server.

## 7. Browser, CSRF, CORS and HTTP behavior

### 7.1 CSRF synchronizer flow

Spring supports storing the expected token in an HTTP session and exposing a bootstrap endpoint; login and logout need CSRF protection too. The selected implementation uses this framework mechanism, not an unsigned cookie-equality check. See [Spring CSRF](https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html) and [OWASP CSRF](https://cheatsheetseries.owasp.org/cheatsheets/Cross-Site_Request_Forgery_Prevention_Cheat_Sheet.html).

1. Add public `GET /api/v1/auth/csrf`. It creates/reads the CSRF-only session and returns `data.token` and `data.headerName="X-CSRF-Token"` in the standard envelope with `Cache-Control: no-store`. It must not authenticate a user, rotate refresh, return session identities or change business state.
2. Use `HttpSessionCsrfTokenRepository` and a matching Spring token request handler. Return the framework-produced token representation, including masking where applicable, and validate it with that same handler. Configure the header name explicitly. Angular keeps this value in memory and supplies it on login, refresh and logout.
3. The independent session cookie is `electromart_csrf_session; HttpOnly; Secure; SameSite=Strict; Path=/api/v1/auth`, with no `Domain` and no persistent `Max-Age`. The server-side context expires after 30 minutes idle. Bound its storage and creation rate. Initial single-node storage may be in memory: server restart/expiry means bootstrap again, not loss of the MySQL refresh family.
4. On login success and logout, invalidate the old CSRF context and cookie to prevent fixation, then require the client to bootstrap a new context before another cookie credential POST. Successful logout-all and password change perform the same cleanup. Refresh itself leaves the CSRF context valid. Explicitly invoke this lifecycle in custom JSON authentication handlers; do not assume a framework form-login handler will execute automatically.
5. Before those POSTs, validate an exact trusted `Origin` (scheme, host and port). If Origin is absent, validate the Referer's exact origin; reject missing, `null` or untrusted origins when neither proves the allowed browser origin. Do not use suffix matching. Reject unsafe cross-site Fetch Metadata where available. Never accept the refresh cookie without the CSRF value merely because SameSite or CORS is configured.
6. A missing/expired CSRF context gives `403 CSRF_INVALID` before any credential/business side effect. Angular can bootstrap and retry that rejected operation once. A timeout has an unknown outcome and is not this safe-retry case.

`SecurityContext` is never persisted in the servlet session. Use a null security-context repository and disable saved-request/login redirects. The CSRF session is not authentication and cannot access business routes. Only the explicitly bearer-only routes may be excluded from CSRF checks; they must require `Authorization: Bearer` even if any cookies are present. Adding another cookie-authenticated unsafe route requires adding its CSRF policy and tests.

### 7.2 Angular coordination and transport

Access tokens never enter localStorage, sessionStorage, IndexedDB, service-worker caches, URLs, analytics or persisted application state. An interceptor attaches them only to the exact trusted API origin plus path, not merely to strings containing `/api`. Do not attach them to asset hosts or external links. Auth JSON and sensitive API responses use `Cache-Control: no-store`; service workers must exclude them. On page reload, get CSRF then refresh once to restore in-memory authentication.

Use one in-flight refresh promise per tab and a same-origin browser lock across tabs, held through receipt of the response. Serialize login/logout/refresh coordination, and broadcast logout/account-change events without broadcasting raw tokens. Re-read shared cookie state through the next serialized HTTP operation. If browser locks are unavailable, support one active POS tab per browser profile at launch and fail safely on detected contention. A token response arriving after a local logout/account change must be discarded using a client auth-generation counter. Do not resurrect a logged-out UI from a late refresh response.

Retry an eligible protected request once after a successful refresh. Never recursively refresh login/refresh/logout failures, retry `403` permission failures or automatically repeat uncertain financial writes. Reuse the same business idempotency key on a permitted checkout/payment retry. A terminal refresh failure clears local auth state and requests login; complete CSRF-protected logout first if an active cookie needs cleanup, including the temporary-password recovery path above. A `503` store failure is an availability error and must not trigger a refresh loop. Broadcast logout helps the UI; server revocation is the enforcement.

Serve production Angular and API from one HTTPS origin, including the shop LAN. Use a certificate trusted by each terminal and renew it before expiry. For development, prefer an Angular `/api` proxy to loopback Spring Boot. An explicitly isolated loopback-only HTTP development profile may disable cookie Secure with dummy data; production must refuse that setting, and it must never be enabled on the LAN. If cross-origin development is needed, allow only exact configured origins with credentials, only required methods/headers, and never `*` or origin reflection. Allow `Authorization`, `Content-Type`, `X-CSRF-Token`, `Idempotency-Key` and the final concurrency header as appropriate. Handle preflight before authentication without granting any business permission.

Expire cookies using the same name, path and domain policy as creation with `Max-Age=0`; preserve Secure/HttpOnly/SameSite attributes. Refresh is never returned in JSON. Cookie path restricts transmission and does not protect against same-origin XSS. Keep third-party scripts out of the POS origin and test browser security policies with Angular and printing.

## 8. Authorization and financial integrity

[RBAC_MATRIX.md](RBAC_MATRIX.md) maps every operation in the current 98-operation API draft. It specifies fixed roles, cashier ownership, read projections, Admin-only profit and privileged administration. Angular route guards only control navigation; Spring controllers/services enforce every rule, including direct HTTP requests and nested records. Unknown endpoints, permissions and unsupported role mutations are denied by default.

Derive initial shop scope from trusted deployment/session state; client-selected `shopId` never expands it. Query authorization must cover list pagination, counts, filters, searches, invoice print, exports, payment allocations and nested return/warranty relationships. Cashier views omit purchase costs, inventory valuation, profit/margins, supplier payment details and other staff's financial history. Manager operational purchase costs are necessarily visible; hiding a compiled profit report does not prevent inference from legitimately accessible operational figures.

Never deserialize JPA entities or accept administrative fields through generic JSON. Separate create/update/action DTOs; allowlist writable properties. Recalculate invoice prices, taxes, stock and outstanding amounts on the server. A cashier cannot bypass payment restrictions using embedded checkout payments, change ownership through DTOs, enter arbitrary price/discount overrides or reuse another actor's idempotency result. Authorize replayed results again before returning them; retain global shop/operation uniqueness to prevent duplicate posting.

Posted invoices, stock movements, payments and audit history are not hard-deleted, including by Admin. Use authorized linked returns, reversals and reasoned adjustments, with transaction locking, positive bounds and idempotency. The last active Admin cannot be deactivated or demoted. For bootstrap and administrative role/activation changes, acquire the dedicated role-administration lock first (the seeded `roles` row for ADMIN), then all affected/acting user rows in ascending ID order, then session rows in ascending ID order; recheck actor authority and the Admin count under those locks. Ordinary auth operations use user -> session -> token order and never acquire the role-administration lock later. Changing a role or security policy is not a way to bypass data-integrity rules.

## 9. Required identity schema additions

The following extends the draft 41-table dictionary. It is a migration specification, not applied DDL. Retain BIGINT primary keys, UTC `DATETIME(6)`, foreign-key checks and authoritative Flyway history under `backend/src/main/resources/db/migration`.

| Object | Required change |
|---|---|
| `users` | Add `security_version BIGINT NOT NULL DEFAULT 0`, `failed_login_count`, `failed_window_started_at`, nullable `locked_until`, and `must_change_password BOOLEAN NOT NULL DEFAULT false`. Establish username canonicalization/unique index rules. |
| New `auth_sessions` | BIGINT PK; `family_id CHAR(36) UNIQUE`; `user_id` and `shop_id` FKs; `security_version`; `created_at`; immutable `expires_at`; nullable `revoked_at` and bounded `revocation_reason`. Index user/revocation/expiry for revoke and cleanup operations. |
| `refresh_tokens` | Preserve unique `token_hash BINARY(32)`; FK `family_id` to the unique session family; add `created_at`, nullable `consumed_at`; keep `expires_at`, `revoked_at`, `replaced_by_id`. Require user/family agreement and at most one unconsumed/unrevoked token per family in the locked service transaction. |
| Ownership fields | Make server-assigned `created_by` mandatory for cashier-owned sales/payments; guard immutability and index `(shop_id,created_by,...)` for scoped queries. Define legacy/imported owner treatment as Admin/Manager-only until explicitly reconciled. |
| `idempotency_keys` | Add immutable server-assigned `actor_user_id` FK to `users`; authorize same-actor replay and rebuild a safe response. Retain the existing UNIQUE `(shop_id,operation,request_key)` so a new actor cannot duplicate a previously posted operation. |
| Roles/permissions | Seed the exact matrix; fixed single assigned business role per active user at launch. Constrain unsupported combinations; serialize Admin-count changes. No raw role/permission JSON assignment. |
| Audit | Extend structured events with outcome, correlation ID, session reference and safe reason; never token/hash/request-body dumps. |

Give the runtime database account only required DML permissions. Use separate migration and backup identities; migrations do not run with a public application endpoint. Exclude runtime UPDATE/DELETE on audit history and use controlled retention maintenance. Service authorization is still required: database privileges alone cannot enforce application row ownership. MySQL listens only on the host/private segment; use encrypted transport if the database is on another host and never expose it publicly.

## 10. Input, output and platform controls

| Risk | Required implementation behavior |
|---|---|
| SQL injection | Bound JPA/query parameters; allowlisted sort/filter fields; no concatenated SQL from request values |
| XSS | Angular template escaping; avoid untrusted HTML/URLs or sanitizer bypasses; sanitize any explicitly supported rich text |
| Mass assignment | Dedicated typed request DTOs; reject unknown/sensitive fields; validate nested IDs and ownership |
| Resource exhaustion | Bounded body size, string/collection lengths, pagination, report date spans, query/export time and concurrent expensive work |
| Data leakage | Safe error envelopes and correlation IDs; no stack traces, SQL, config, filesystem paths or secret-bearing errors |
| Clickjacking/browser abuse | CSP with `frame-ancestors 'none'`, `object-src 'none'`, restrictive source lists and Angular-compatible script/style nonces; `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff`, restrictive Referrer/Permissions policies |
| Transport | TLS on LAN and internet; HSTS only on properly provisioned HTTPS hosts, without blindly enabling preload/includeSubDomains |
| Management exposure | Health details, actuator endpoints, API explorer and debug consoles restricted to authorized operators/private interfaces |
| Build/dependencies | Pin supported compatible versions; reproducible Maven/npm builds, dependency/security checks and minimum CI token permissions |

Roll out CSP after verifying compiled Angular behavior, Material components and invoice printing; do not weaken it globally to solve a single inline resource. Keep auth payloads out of proxy/APM body capture and browser error telemetry. Scan for committed secrets and vulnerable dependencies in CI. Enable GitHub secret scanning/push protection where the repository plan supports them; use a CI/local scanner as needed. These capabilities are requirements to configure, not claims that repository settings are already enabled.

## 11. Configuration, secrets and audit

Database credentials and external service credentials come from environment-specific secret configuration. Prefer protected mounted files/stores for private keys. Angular configuration is public and must contain no private key, DB credential or backup token. Commit only templates with inert placeholders. Keep development, test and production credentials separate; exclude secrets from Docker build layers, command histories and logs. Startup validates required configuration and fails without it. A `.gitignore` entry alone cannot remove a secret already committed: rotate exposed credentials and remediate the exposure through an audited process.

Audit successful/failed login, lock/unlock, refresh reuse, logout/logout-all, password changes/recovery, activation/role changes, price changes, stock adjustment, invoice/return posting, payment/reversal, expense changes, settings and backup/restore. Record UTC timestamp, actor where known, shop, action, outcome, affected ID, correlation ID and allowlisted before/after values. Never log passwords, password hashes, refresh-token digests, access/refresh/CSRF tokens, Authorization/Cookie/Set-Cookie headers, private keys or entire request bodies. Mask customer contact data outside authorized business views. Authentication logs should not become an account-enumeration endpoint.

Business audit writes commit with their business transaction. Failed login and reuse-revocation events use a path that preserves them when a request fails. Restrict audit reading to Admin, make application history append-only, protect rotated log files and alert on logging/storage failure. Bound repeated-failure telemetry without dropping the security state change. Audit/data retention durations require an owner-approved operational/legal policy before live data; the approved 30-day backup retention is not automatically the business-record retention period.

## 12. Backup, restore and incident response

Run daily backups with a separate least-privilege identity. Use a maintained backup mechanism providing authenticated AES-256 encryption (for example AES-256-GCM with correctly managed unique nonces), integrity verification and protected key recovery. Do not design a new cryptographic file format. Keep encryption keys separate from ciphertext and test their recovery. Store local encrypted copies with restricted host permissions, deliver encrypted copies to restricted cloud storage when connectivity permits, and retain 30 days. A disconnected cloud job must report its last successful off-host copy and retry without exposing credentials.

Cloud credentials must be scoped to the backup location; separate ordinary upload privileges from restore/destructive retention privileges where supported. `backup_history` stores safe object references/checksums/status, never signed credential-bearing URLs. Schedule monitoring of freshness, job failures, disk capacity and cloud backlog. Shop data remains locally authoritative; backups do not implement synchronization.

Restore into an isolated environment first, verify integrity/schema and reconcile stock, invoices and payments. Before reopening a restored instance, revoke all restored sessions/refresh families, advance security state and replace the trusted signing-key set so old credentials cannot be resurrected by stale backup state. Supply current external secrets deliberately; do not restore old secret files automatically. Confirm that recovered passwords/account status are current or require controlled resets for affected accounts. Record operator, backup identity, completion and verification results.

Perform a restore exercise at least monthly and after material backup changes. Measure RPO from the latest recoverable copy and RTO from incident start to verified service restoration. A daily schedule alone does not prove the proposed 24-hour RPO or 4-hour RTO, particularly during a prolonged connectivity or hardware incident.

On suspected credential compromise: contain access, revoke the affected family or all user sessions as appropriate, rotate exposed keys/passwords/service credentials, preserve sanitized evidence, identify affected operations, restore only verified state and document recovery. Backups/restores are Admin-authorized operator actions in this baseline; no web backup-download/restore endpoint exists in the current API and none is implicitly public.

## 13. Reconciliation and implementation order

Keep these gaps explicit until resolved in code and updated contracts; documentation approval does not check them off.

| Existing source | Required follow-through |
|---|---|
| Architecture security references | HLD/LLD now point to this file; their target access-revocation and CSRF behavior still requires the complete authentication implementation. |
| API/OpenAPI auth routes | Add `GET /auth/csrf`, login CSRF header/origin policy, cleanup semantics for logout, `409 AUTH_SESSION_EXISTS`, `403 CSRF_INVALID` / `PASSWORD_CHANGE_REQUIRED`, `503` auth-store failure, required auth claims and cookie/no-store response details. |
| Token/password/user DTOs | Required access fields and expiry, no raw refresh JSON; password fields write-only, separate create/update/password-change contracts, first-login restriction and safe User projection. |
| API permission labels | Apply the exact customer-create, payment-collection and Admin-only profit changes in the RBAC matrix. A broad `reports:read` or `customers:write` is insufficient. |
| API generic schemas | Define role-specific response fields, cashier scope filters and immutable ownership; fix payment direction/party requirements and prevent cost leakage through generic objects. |
| Database/ER draft | Add session/family state and the section 9 fields/constraints; reflect the new table in the ER diagram and verify migration ordering on MySQL. |
| Frontend | Implement in-memory auth, CSRF bootstrap, trusted-origin interceptor, tab coordination and controlled logout/retry UX. |
| Operations | Provision TLS and external secrets; benchmark limits; configure backup/restore, dependency checks and audit retention. |

Implementation sequence: pin supported dependencies; reconcile OpenAPI and migrations; implement password/login/CSRF; implement refresh/revocation and MySQL concurrency tests; enforce the RBAC matrix and safe DTOs; integrate Angular; complete operational/recovery tests. Track evidence in [SECURITY_CHECKLIST.md](SECURITY_CHECKLIST.md). No release with real shop data should describe these planned controls as tested until the corresponding evidence exists.
