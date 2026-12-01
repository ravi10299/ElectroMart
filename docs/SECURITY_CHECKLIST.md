# ElectroMart Security Implementation and Verification Checklist

**Status: authentication, catalogue and trade authorization implemented; full release acceptance pending.** [Implemented authentication](AUTHENTICATION.md) covers local first-Admin provisioning, password/CSRF/JWT handling, refresh rotation, current-session authorization, revocation and Angular session handling. The [API contract](openapi.yaml) reconciles seven auth, 25 catalogue and seven pricing/barcode operations. Catalogue/trade role/scope, version and transactional audit checks are implemented. Remaining business authorization, complete frontend/POS acceptance and operational controls below remain incomplete; this milestone does not accept the full release gates.

## Backend milestone evidence

Inspect the matching commit's [Backend CI run](https://github.com/ravi10299/ElectroMart/actions) together with these tests. Full-control checkboxes below may include additional frontend, recovery or deployment requirements and remain separate from this implementation evidence.

| Evidence | Coverage |
|---|---|
| `PasswordServiceTest` | BCrypt12, salts, exact Unicode/UTF-8 bounds, no normalization/truncation, common-password screen, ASCII usernames |
| `JwtTokenServiceTest` | Required claims, type/algorithm/key allowlist, expiry/skew, configured transport and key validity |
| `SecurityConfigTest` | CSRF/origin boundary, cookie-only rejection, no session authentication, safe errors, request bounds, exact catalogue/trade permission checks and closed unimplemented routes |
| `SigningKeyToolTest` | Real RSA signing, key preservation, incomplete pairs, POSIX/Windows owner permissions and symlink handling |
| `DatabaseBootstrapIT` | MySQL migrations, permission seeds, relationships/expiry constraints, prohibited price-history changes and audit/barcode deletion |
| `TradeFlowIT` | Selling-price and barcode permissions, immutable revisions, exact lookup, version conflicts, coherent reads and transactional rollback |
| `AuthFlowIT` | Real HTTP/MySQL login, durable lockout, refresh concurrency/reuse, immediate revocation, password-change restriction and concurrent first Admin |
| `CatalogValidationTest` / `CatalogFlowIT` | Strict catalogue inputs, role/scope filtering, optimistic versions, duplicate/reference constraints, base-unit invariants, concurrent writes and transactional audit |

The [frontend test suite](../frontend/README.md#verification) adds in-memory credentials, bounded read retries, CSRF recovery, cross-tab coordination, forced-password recovery and browser login/reload/logout checks. Read the exact commit's Frontend CI result: fixture browser tests and real Spring/MySQL tests are separate evidence. Browser support requires Web Locks and BroadcastChannel; the optional single-tab fallback is not implemented. The [dependency status](../frontend/README.md#dependency-status) records a moderate development-tool advisory rather than treating the audit as entirely clean.

Expired-token row cleanup, live TLS/proxy/secret provisioning, password-cost/traffic benchmarking and recovery exercises are still pending. The denylist is a finite vendored common-password screen; its documented update procedure is not an automated breach-monitoring service.

Every box is intentionally unchecked. An approved design, a successful Markdown review, or the presence of a test file is not evidence that a control works. Replace `Pending` with a commit/test-run reference, a redacted configuration inspection, or a dated operational result before checking an item. Never attach real passwords, tokens, private keys, or unmasked customer data as evidence.

Owner labels describe responsibilities, not assigned people: **Backend**, **Frontend**, **QA**, and **Operations**. QA verifies the expected result; implementation owners resolve failures. Work through the gates in order. A release may proceed only when its applicable controls have evidence; any explicitly deferred feature must remain inaccessible and its limitation must be documented.

## Gate 1 — Reconcile contracts and persistent state

- [ ] Gate accepted after all rows below have evidence.

| Done | ID | Verification and expected result | Owner | Evidence |
|---|---|---|---|---|
| [ ] | SEC-01 | Update API/OpenAPI permissions to the RBAC matrix, including customer creation versus modification and Admin-only profit access. Every implemented HTTP method/path has an explicit decision; unmapped operations are denied. | Backend + QA | Pending |
| [ ] | SEC-02 | Add the public `GET /api/v1/auth/csrf` contract, cookie attributes, `X-CSRF-Token`, trusted-origin policy, `403 CSRF_INVALID`, `409 AUTH_SESSION_EXISTS`, and `503` authorization-store failure. No refresh value appears in any JSON schema. | Backend | Pending |
| [ ] | SEC-03 | Replace security-relevant generic DTOs with explicit request/response schemas. Password inputs are write-only; user responses exclude hashes, lockout internals, token digests, and credentials. Validate the resulting OpenAPI document. | Backend + QA | Pending |
| [ ] | SEC-04 | Add Flyway migrations for authoritative `auth_sessions`, refresh-token relationships, user security generation, and login failure/lock timestamps required by the design. Existing logical-table counts are updated honestly. | Backend | Pending |
| [ ] | SEC-05 | Run identity migrations on supported real MySQL. Unique token digests, user/session foreign keys, replacement links, UTC precision, indexes, and expiry/revocation constraints behave as intended. | Backend + QA | Pending |
| [ ] | SEC-06 | Persist session absolute expiry and revocation separately from servlet CSRF state. Restarting the application does not reset lockouts or revive a revoked authentication session. | Backend + QA | Pending |
| [ ] | SEC-07 | Seed the approved roles and explicit permissions without a default password. Role assignments, user activation, and last-active-Admin protection cannot be bypassed through generic update DTOs. | Backend + QA | Pending |
| [ ] | SEC-08 | Define persistent trusted actor/shop ownership needed for Cashier sale and receipt scope. Historical ownership cannot be rewritten by client input or a routine edit. | Backend | Pending |
| [ ] | SEC-09 | Retain consumed refresh digests for the family's replay-detection lifetime. Cleanup removes only eligible expired records and cannot erase evidence needed to detect reuse of a live family. | Backend + QA | Pending |
| [ ] | SEC-10 | Reconcile older `SECURITY.md` references and outstanding API/database security notes with the new documents. Record chosen framework versions and verify their actual security configuration APIs before coding examples are treated as executable. | Backend | Pending |

## Gate 2 — Passwords, bootstrap, and login abuse

- [ ] Gate accepted after all rows below have evidence.

| Done | ID | Verification and expected result | Owner | Evidence |
|---|---|---|---|---|
| [ ] | SEC-11 | Controlled bootstrap creates one first Admin under concurrency, without default credentials. Temporary staff credentials set `must_change_password`; only self-inspection, password change, and logout operations work until change. Refresh returns `403 PASSWORD_CHANGE_REQUIRED`; test reload/expiry recovery through logout, new CSRF bootstrap and password login. | Backend + Frontend + Operations + QA | Pending |
| [ ] | SEC-12 | Store BCrypt hashes with strength 12 and encoder-generated salts. Two accounts with the same test password have different stored hashes; verification uses the supported password encoder. | Backend + QA | Pending |
| [ ] | SEC-13 | Enforce at least 12 Unicode code points and at most 72 UTF-8 bytes on password creation/change and the prescribed limits on login. Test multibyte boundaries; reject excessive bytes without truncation. | Backend + QA | Pending |
| [ ] | SEC-14 | Preserve accepted passwords exactly: no silent trimming, case conversion, or normalization. Test leading/trailing spaces and supported Unicode; invalid representations receive a defined validation response. | Backend + QA | Pending |
| [ ] | SEC-15 | Reject known compromised/common passwords using the approved local validation mechanism without sending the user's plaintext password to another service. Password change requires the current password. | Backend + QA | Pending |
| [ ] | SEC-16 | Unknown username, wrong password, disabled account, and locked account produce the same generic authentication failure shape. Dummy hash verification and bounded work avoid an obvious user-enumeration timing shortcut. | Backend + QA | Pending |
| [ ] | SEC-17 | Five failures within 15 minutes trigger a 15-minute login lock. Test fourth/fifth attempts, expired-window restart, success reset, and lock-expiry counter reset. Existing authenticated sessions remain valid unless separately revoked. | Backend + QA | Pending |
| [ ] | SEC-18 | Concurrent failed logins update counters atomically. Requests during an active lock do not extend its deadline; restart and multiple source IPs cannot reset or evade the account policy. | Backend + QA | Pending |
| [ ] | SEC-19 | Enforce configured source/global authentication throttles and bounded expensive-hash concurrency. Test shared-shop LAN traffic, spoofed forwarding headers, burst abuse, and the documented `429`/retry response without account disclosure. | Backend + QA | Pending |
| [ ] | SEC-20 | Measure cost-12 login latency and authentication capacity on the intended server. Account recovery and emergency Admin access use the documented controlled process and revoke affected credentials; there is no public bypass endpoint. | Backend + Operations | Pending |

## Gate 3 — Access tokens and refresh rotation

- [ ] Gate accepted after all rows below have evidence.

| Done | ID | Verification and expected result | Owner | Evidence |
|---|---|---|---|---|
| [ ] | SEC-21 | Successful login returns an RS256 access token with nominal lifetime at most 15 minutes and approved claims; refresh appears only in its HttpOnly cookie. Login with an active refresh family returns `409 AUTH_SESSION_EXISTS` without creating another family. | Backend + QA | Pending |
| [ ] | SEC-22 | Reject unsigned, wrong-algorithm, wrong-key, tampered, malformed, and oversized JWTs with `401`. Reject unknown `kid`; token-controlled URLs or paths cannot select remote keys or local files. | Backend + QA | Pending |
| [ ] | SEC-23 | Require and validate issuer, audience, subject, session ID, security generation, and time claims. Test expiry, future validity, missing claims, wrong types, and explicit clock-skew boundaries. | Backend + QA | Pending |
| [ ] | SEC-24 | Generate refresh values with at least 256 bits of cryptographic randomness. Persist only their SHA-256 digests; database inspection and application telemetry reveal no usable refresh values. | Backend + QA | Pending |
| [ ] | SEC-25 | Rotation consumes one predecessor and creates exactly one successor within a transaction. After commit the old value cannot mint another access token; the replacement relationship is retained. | Backend + QA | Pending |
| [ ] | SEC-26 | Refresh session expiry is seven days from login. Rotation does not slide this deadline; cookie lifetime is bounded by time remaining, and access is rejected once the session deadline is reached. | Backend + QA | Pending |
| [ ] | SEC-27 | Reusing a consumed refresh value revokes its entire family, including the latest successor. Subsequent access/refresh authorization fails; unrelated device sessions remain unaffected unless a broader security event requires revocation. | Backend + QA | Pending |
| [ ] | SEC-28 | Verify reuse revocation and its audit record remain committed after the endpoint returns `401`. An exception-to-error conversion must not roll back the security action. | Backend + QA | Pending |
| [ ] | SEC-29 | Unknown, expired, revoked, malformed, and missing refresh values fail without revealing token existence or issuing credentials. No authentication endpoint accepts refresh credentials from query parameters or JSON. | Backend + QA | Pending |
| [ ] | SEC-30 | Simulate failure before commit and response loss after commit. Before commit, no partial successor survives; after commit, the client follows the documented re-login policy without unbounded retries or an undocumented replay grace period. | Backend + Frontend + QA | Pending |

## Gate 4 — Revocation and transactional races

- [ ] Gate accepted after all rows below have evidence.

| Done | ID | Verification and expected result | Owner | Evidence |
|---|---|---|---|---|
| [ ] | SEC-31 | Every protected request checks fresh authoritative user, session, security-generation, and role state. Disabled/revoked credentials are rejected despite a cryptographically valid unexpired JWT. | Backend + QA | Pending |
| [ ] | SEC-32 | Authorization-store unavailability returns sanitized `503` and prevents protected operations. There is no fallback to JWT claims or stale permissions, successful business mutation, or automatic refresh loop for this service failure. | Backend + Frontend + QA | Pending |
| [ ] | SEC-33 | Logout revokes the cookie's family, clears matching cookies, and invalidates copied access tokens at their next check. With valid CSRF/origin, absent/expired/revoked refresh or expired access still receives the same `200` cleanup response. | Backend + QA | Pending |
| [ ] | SEC-34 | Logout-all revokes every current family for the authenticated user. Concurrent refresh cannot leave a usable replacement behind after revocation commits. | Backend + QA | Pending |
| [ ] | SEC-35 | Password change and account deactivation revoke affected sessions and advance security state atomically. An in-flight login using stale password/security state cannot issue a valid new session afterward. | Backend + QA | Pending |
| [ ] | SEC-36 | Role/permission changes invalidate affected authorization state. Old access tokens cannot continue using removed permissions; role-edit concurrency is serialized consistently for all affected users. | Backend + QA | Pending |
| [ ] | SEC-37 | Verify normal auth lock order `users → auth_sessions → refresh_tokens`, followed by business locks. Admin/activation mutations acquire the designated ADMIN-role lock first and then sorted actor/target user locks. Exercise competing bootstrap, refresh, revoke, password, and role operations on MySQL. | Backend + QA | Pending |
| [ ] | SEC-38 | State-changing service transactions acquire shared user/session locks, recheck authorization, and hold them to commit. Security mutations use exclusive locks; after they commit, later business writes cannot use revoked state. | Backend + QA | Pending |
| [ ] | SEC-39 | Race two refresh requests for the same predecessor. At most one rotation succeeds; detected reuse revokes the family, and no branch of independently valid successors survives. | Backend + QA | Pending |
| [ ] | SEC-40 | Verify rollback and retry behavior for deadlocks, audit-write failure, and refresh insertion failure. Retrying business work preserves idempotency; security failures cannot silently leave authenticated or partially posted state. | Backend + QA | Pending |

## Gate 5 — CSRF, cookies, and browser lifecycle

- [ ] Gate accepted after all rows below have evidence.

| Done | ID | Verification and expected result | Owner | Evidence |
|---|---|---|---|---|
| [ ] | SEC-41 | `GET /api/v1/auth/csrf` creates/loads a synchronizer token and returns no-store JSON without authenticating a user. It does not rotate, revoke, or expose refresh credentials. | Backend + QA | Pending |
| [ ] | SEC-42 | The CSRF-only servlet session uses `electromart_csrf_session`, Secure, HttpOnly, SameSite=Strict, no Domain, and `Path=/api/v1/auth`; memory-only storage expires after 30 idle minutes. | Backend + QA | Pending |
| [ ] | SEC-43 | No authenticated `SecurityContext`, saved login request, or alternate credential is stored in the servlet session. Supplying only its cookie never authenticates a bearer-protected API. | Backend + QA | Pending |
| [ ] | SEC-44 | Login, refresh, and logout require a matching `X-CSRF-Token`. Missing, forged, wrong-session, or stale tokens return `403` before authentication/session mutations; test the configured Spring masked-token handler end to end. | Backend + Frontend + QA | Pending |
| [ ] | SEC-45 | Those cookie-sensitive POSTs accept only the exact configured Origin; use exact Referer-origin validation only when Origin is absent, and reject when both are absent. Test `null`, lookalike hosts, alternate ports, and untrusted subdomains. | Backend + QA | Pending |
| [ ] | SEC-46 | Login/logout rotate the CSRF context; refresh retains it. Logout-all/password change also clear cookies and local auth state. Other tabs recover through fresh bootstrap; late token responses cannot resurrect a logged-out UI, and recovery never repeats a completed mutation. | Backend + Frontend + QA | Pending |
| [ ] | SEC-47 | After CSRF idle expiry or application restart, bootstrap creates valid new CSRF state while an unexpired database refresh family remains usable. CSRF loss alone does not extend authentication lifetime. | Backend + Frontend + QA | Pending |
| [ ] | SEC-48 | Bearer-only writes, logout-all, and password change are explicitly CSRF-exempt only because they reject cookie-only authentication. GET/HEAD/OPTIONS cannot perform logout, posting, or other business changes. | Backend + QA | Pending |
| [ ] | SEC-49 | Access tokens remain in memory, never browser storage, URLs, service-worker caches, logs, or analytics. Refresh cookie is HttpOnly, Secure, SameSite=Strict, host-only, with `/api/v1/auth` path and bounded lifetime. | Frontend + Backend + QA | Pending |
| [ ] | SEC-50 | Interceptors attach credentials only to the resolved trusted API destination. Refresh is single-flight across supported same-origin tabs, retries are bounded, and logout/account-change events clear every tab's in-memory authentication state. | Frontend + QA | Pending |

## Gate 6 — Authorization, data exposure, and business integrity

- [ ] Gate accepted after all rows below have evidence.

| Done | ID | Verification and expected result | Owner | Evidence |
|---|---|---|---|---|
| [ ] | SEC-51 | Exercise every implemented operation with Admin, Manager, Cashier, missing credentials, and revoked credentials. Route/method and service checks enforce the matrix; Angular guards alone are never the permission boundary. | Backend + Frontend + QA | Pending |
| [ ] | SEC-52 | Manager cannot access profit, users/roles, settings, audit logs, or backup/restore administration. Cashier cannot reach purchases/suppliers, returns, expenses, reports, administrative writes, or other explicitly denied operations. | Backend + QA | Pending |
| [ ] | SEC-53 | Cashier customer creation/view works with allowed fields; update, deactivate, and financial/security metadata mutation fail. Test both omitted and maliciously supplied fields rather than trusting hidden form controls. | Backend + QA | Pending |
| [ ] | SEC-54 | Cashier sales, invoice, payment, and dashboard queries enforce the exact own-record scope. Altered IDs, filters, pagination, aggregates, and direct URLs cannot expose another Cashier's records or record existence. | Backend + QA | Pending |
| [ ] | SEC-55 | Cashier receipt creation accepts only the approved customer/sale scope and inbound direction. Supplier payments, refunds, reversals, over-allocation, unrelated customers, and forged creator/shop IDs are rejected atomically. | Backend + QA | Pending |
| [ ] | SEC-56 | Cashier catalog, inventory, sales, warranty, and dashboard DTOs omit purchase cost, stock valuation, and profit/margin fields. Check nested objects, exported files, invoice rendering, errors, sort/filter options, and aggregate metadata. | Backend + Frontend + QA | Pending |
| [ ] | SEC-57 | Admin-only profit permission is checked independently of operational report permissions. Manager access to approved purchasing/cost data is documented honestly; it is not described as preventing all possible profit inference. | Backend + QA | Pending |
| [ ] | SEC-58 | Derive shop/actor identity from trusted authorization context and validate every referenced document/item/party. Cross-shop and mixed-owner payloads fail even when each individual ID exists. | Backend + QA | Pending |
| [ ] | SEC-59 | Parameterized persistence, allowlisted sort/filter fields, bounded inputs, and explicit DTO mapping resist injection and mass assignment. Server recomputes prices/tax/totals and enforces approved discounts and positive payment/quantity rules. | Backend + QA | Pending |
| [ ] | SEC-60 | Posted financial records remain immutable for every role, including Admin. Corrections use authorized returns/reversals; idempotent replay rechecks current authorization and cannot disclose another user's cached result. | Backend + QA | Pending |

## Gate 7 — Transport, secrets, audit, and deployment

- [ ] Gate accepted after all rows below have evidence.

| Done | ID | Verification and expected result | Owner | Evidence |
|---|---|---|---|---|
| [ ] | SEC-61 | Shop-LAN and production browser/API traffic uses trusted HTTPS. Refresh/CSRF Secure cookies work on the chosen origin; an HTTP-only LAN deployment cannot silently disable the security profile. | Operations + QA | Pending |
| [ ] | SEC-62 | Verify exact CORS origins, methods, and headers. Credentialed responses never use a wildcard origin; disallowed origins receive no browser permission, and preflight does not bypass endpoint authorization. | Backend + QA | Pending |
| [ ] | SEC-63 | Trust forwarding headers only from the configured reverse proxy. Public hosts, redirect destinations, generated URLs, origin decisions, and IP throttles cannot be influenced through forged proxy headers. | Operations + Backend + QA | Pending |
| [ ] | SEC-64 | Verify CSP, frame restrictions, content-type protections, and HTTPS-only transport settings against the actual Angular build. Stored customer/product text renders as text; unsafe HTML and sanitization bypasses are absent. | Frontend + Operations + QA | Pending |
| [ ] | SEC-65 | Auth responses and sensitive authenticated payloads follow the no-store/cache policy. Swagger, detailed health/Actuator endpoints, debug pages, and database ports are restricted according to deployment access rules. | Backend + Operations | Pending |
| [ ] | SEC-66 | Signing private keys, database credentials, bootstrap material, and backup keys come from external protected configuration. Missing secrets fail startup; example files contain placeholders and the runtime MySQL account has least privilege. | Backend + Operations | Pending |
| [ ] | SEC-67 | Rehearse normal signing-key rotation and emergency compromise response. Accepted public-key overlap is bounded; retired/unknown keys fail, and emergency revocation also invalidates relevant sessions. | Backend + Operations + QA | Pending |
| [ ] | SEC-68 | Record required login, logout, password, user/permission, price, stock, invoice, return, payment, settings, backup, and restore events with trusted actor/time/correlation data. Test success and denied/failed security outcomes. | Backend + QA | Pending |
| [ ] | SEC-69 | Inspect application, proxy, tracing, exception, audit, and build logs using canary test secrets. Passwords, Authorization/Cookie/Set-Cookie values, refresh digests, keys, and unnecessary personal data never appear; untrusted text cannot forge log entries. | Backend + Operations + QA | Pending |
| [ ] | SEC-70 | Restrict audit alteration/deletion and record privileged access. Run dependency and repository-secret checks available for this private repository; record tool coverage and address findings without claiming unavailable GitHub features are enabled. | Backend + Operations | Pending |

## Gate 8 — Backup, recovery, and release evidence

- [ ] Gate accepted after all rows below have evidence.

| Done | ID | Verification and expected result | Owner | Evidence |
|---|---|---|---|---|
| [ ] | SEC-71 | The scheduled daily backup produces a consistent database copy with required schema/version metadata. Job failures and missed runs are observable; a success entry requires verified completion. | Operations + QA | Pending |
| [ ] | SEC-72 | Backups use an authenticated AES-256 encryption mechanism from maintained tooling. Verify wrong-key and tampered-ciphertext failures, restricted key access, and recovery of the separately protected decryption key. | Operations + QA | Pending |
| [ ] | SEC-73 | Enforce the approved 30-day backup retention and restricted storage access. Test that local temporary plaintext, logs, object references, and upload errors do not expose data or embedded credentials. | Operations + QA | Pending |
| [ ] | SEC-74 | During internet outage, encrypted backup upload queues/retries safely while the healthy shop LAN remains operational. A failed local server/LAN does not permit unauthenticated or unvalidated browser-only financial writes. | Operations + QA | Pending |
| [ ] | SEC-75 | Restore a selected encrypted backup into an isolated environment and verify schema, counts, posted records, inventory/payment reconciliation, and integrity. Record the actual restore result, not only successful decryption. | Operations + Backend + QA | Pending |
| [ ] | SEC-76 | Before restored service accepts traffic, invalidate all restored authentication sessions and refresh families and renew the prescribed security/key state. Tokens issued before backup/restore cannot authenticate afterward. | Operations + Backend + QA | Pending |
| [ ] | SEC-77 | Measure achieved recovery point and recovery time in the restore exercise against targets RPO 24 hours and RTO 4 hours. Record the data-loss window, elapsed time, assumptions, and any unmet target. | Operations + QA | Pending |
| [ ] | SEC-78 | Verify backup/restore administration is Admin-only through the defined operational procedure. Any future HTTP endpoints require explicit API contracts, authentication, authorization, audit, and separate review before being exposed. | Operations + Backend + QA | Pending |
| [ ] | SEC-79 | Complete the relevant negative, replay, multi-tab, concurrency, and authorization tests above against supported browser/Spring/MySQL versions. Attach reproducible results and resolve all security-blocking failures. | QA | Pending |
| [ ] | SEC-80 | Confirm API/OpenAPI, migration schema, backend enforcement, frontend behavior, deployment configuration, and these security documents agree. Record release evidence and remaining intentionally unavailable features; do not present unchecked controls as implemented. | Backend + Frontend + Operations + QA | Pending |

## Evidence record

For each completed row, record the implementation commit, environment/version, test or inspection reference, date, verifier, and observed result. Keep confidential evidence in its approved restricted location and link only the redacted summary. A change to authentication, permissions, cookies/origins, schema, signing keys, proxying, or backup tooling reopens the affected controls; it does not require repeating unrelated checks without a concrete reason.

This file defines acceptance work. At creation, all **80 controls and all 8 gate decisions remain pending**.
