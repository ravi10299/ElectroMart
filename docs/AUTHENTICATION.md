# ElectroMart authentication: implementation guide

30 November 2026

The backend implements local first-Admin provisioning and seven authentication endpoints. Password verification creates an authoritative MySQL session and two different credentials: a short-lived signed access JWT and an opaque refresh credential. Every protected request also checks current database state, so a valid signature alone does not keep a revoked session alive.

This guide describes the current code. [SECURITY_DESIGN.md](SECURITY_DESIGN.md) remains the wider target, and [SECURITY_CHECKLIST.md](SECURITY_CHECKLIST.md) tracks controls beyond this milestone. The Angular client implements login, account details and password change; section 10 maps its session handling to the server. [Catalogue metadata](CATALOGUE.md) adds 25 explicitly authorized operations and Angular screens. Staff-management, inventory, billing and other unimplemented routes remain denied, including for an authenticated Admin. For installation and upgrade commands, use [DEVELOPMENT_SETUP.md](DEVELOPMENT_SETUP.md).

## 1. Components and responsibilities

| Component | Implemented responsibility |
|---|---|
| [SecurityConfig](../backend/src/main/java/com/electromart/config/SecurityConfig.java) | Exact public/authenticated route rules, bearer validation, synchronizer CSRF, security headers, no saved authentication session, bounded CSRF-session storage |
| [AuthBoundaryFilter](../backend/src/main/java/com/electromart/auth/web/AuthBoundaryFilter.java) | Correlation IDs, no-store responses, source/global request limits, exact Origin/Referer checks, Fetch Metadata checks and bounded auth request bodies |
| [AuthController](../backend/src/main/java/com/electromart/auth/web/AuthController.java) | Typed requests, safe response projections, access-token responses and explicit cookie/CSRF lifecycle |
| [PasswordService](../backend/src/main/java/com/electromart/auth/PasswordService.java) | Username canonicalization, password bounds, offline denylist, BCrypt and bounded expensive password work |
| [JdbcAuthService](../backend/src/main/java/com/electromart/auth/JdbcAuthService.java) | Transactional login/lockout, refresh rotation, revocation, password changes, current authorization state and sanitized audit events |
| [JwtTokenService](../backend/src/main/java/com/electromart/auth/JwtTokenService.java) | External RSA key loading, RS256 issuance, strict header/claim validation and database-backed principal resolution |
| [AuthCookies](../backend/src/main/java/com/electromart/auth/web/AuthCookies.java) | Refresh-cookie creation, lifetime clamping and matching cookie deletion |
| [AuthRateLimiter](../backend/src/main/java/com/electromart/auth/AuthRateLimiter.java) | Bounded single-node fixed-window counters with `429` and `Retry-After` |
| [BootstrapService](../backend/src/main/java/com/electromart/maintenance/BootstrapService.java) | First Admin and single-shop provisioning under the dedicated ADMIN-role database lock |
| [SigningKeyTool](../backend/src/main/java/com/electromart/maintenance/SigningKeyTool.java) | Explicit external RSA key generation, restrictive file permissions and preservation of existing key pairs |

The [AuthOperations interface](../backend/src/main/java/com/electromart/auth/AuthOperations.java) separates HTTP behavior from database state. Internal [SessionCredentials](../backend/src/main/java/com/electromart/auth/SessionCredentials.java) carries the raw refresh value only long enough to create its cookie; the controller never serializes that object. Credential-bearing request/token records have redacted `toString()` implementations.

## 2. HTTP contract

All paths below include the `/api/v1/auth` prefix. Success uses `{success, message, data, timestamp}`. Errors use `{success:false, code, message, errors, correlationId, timestamp}`; request values, SQL and stack traces are not returned. Every response receives `Cache-Control: no-store` and a server-generated correlation ID.

| Method and path | Required identity/protection | Request and successful response |
|---|---|---|
| `GET /api/v1/auth/csrf` | Public, rate limited | No credentials required; `data.token` and `data.headerName="X-CSRF-Token"` |
| `POST /api/v1/auth/login` | CSRF session/header plus trusted Origin | JSON `username,password`; `data.accessToken,tokenType,expiresIn,expiresAt`; refresh cookie |
| `POST /api/v1/auth/refresh` | Refresh cookie plus CSRF session/header and trusted Origin | No credential body; replacement access response and refresh cookie |
| `POST /api/v1/auth/logout` | CSRF session/header plus trusted Origin | No target-user/session body; the same successful cleanup response for missing, invalid, expired or revoked refresh credentials |
| `GET /api/v1/auth/me` | Bearer access JWT | `data.id,username,displayName,role,permissions,shopId,mustChangePassword` |
| `POST /api/v1/auth/logout-all` | Bearer access JWT | Revoke all sessions of the authenticated user; cleanup response |
| `POST /api/v1/auth/change-password` | Bearer access JWT | JSON `currentPassword,newPassword`; update password and require a fresh login |

`refresh`, `logout` and `logout-all` accept an absent body or an empty JSON object; supplied unknown fields are rejected. Auth POST bodies are capped at 4 KB, including bodies sent without a Content-Length. Login and password-change DTOs reject unknown fields, so clients cannot bind roles, password hashes or server-owned identity fields.

The public health route remains exactly `GET /actuator/health`. It is not a wildcard for other Actuator routes or methods. Form login and HTTP Basic are disabled. Refresh cookies and CSRF sessions cannot authenticate `/me`, password change, logout-all or business routes.

## 3. Login and protected-request flow

1. The client obtains `/auth/csrf`, retains the masked token in memory and keeps the CSRF session cookie.
2. The login POST supplies the token in `X-CSRF-Token`, the trusted Origin and the JSON credentials. Cheap request/origin limits and CSRF validation run before password work.
3. If the browser already presents a refresh credential belonging to an active family, login returns `409 AUTH_SESSION_EXISTS`. The client must resume that session or log out before switching accounts. A consumed predecessor can still identify an active family after a lost refresh response.
4. `JdbcAuthService.login` canonicalizes the username, locks its user row, checks active/lock state and verifies BCrypt while holding that lock. Unknown, inactive, locked and incorrect credentials receive the same `401 INVALID_CREDENTIALS` response. Unknown/invalid cases perform bounded dummy BCrypt work.
5. A successful transaction resets login failures, creates a random session-family UUID, fixes its seven-day absolute expiry, stores one refresh-token digest and appends the login audit event. Shop identity comes from the single configured server-side shop, never a request field.
6. After the transaction commits, the controller issues the access JWT, sets the refresh cookie and invalidates the old CSRF context/cookie. The next cookie-authenticated POST therefore needs a new CSRF bootstrap.

The access-request boundary is deliberately stateful:

```mermaid
sequenceDiagram
    participant C as Client
    participant S as Security and JWT
    participant A as Auth service
    participant D as MySQL
    C->>S: Bearer request
    S->>S: Verify trusted key, type, claims and time
    S->>A: Resolve current identity
    A->>D: Read user and session with shared locks
    A->>D: Read current shop, role and permissions
    alt Inactive, expired, revoked or stale generation
        A-->>S: Reject identity
        S-->>C: 401
    else Database unavailable
        A-->>S: Store unavailable
        S-->>C: 503
    else Current identity valid
        A-->>S: Trusted AuthPrincipal
        S->>S: Enforce exact route rule
        S-->>C: Auth response or 403 for denied route
    end
```

Database checks include `active`, user/session `security_version`, session expiry/revocation, user ownership, trusted shop and the single assigned business role. Permissions come from current database rows rather than JWT role claims. Authorization-store failure never falls back to trusting the JWT alone. These reads complete before the controller runs. Catalogue services repeat authorization inside their READ_COMMITTED transaction, retaining user/session shared locks through the metadata mutation and audit commit. Future business mutations must follow the same in-transaction authorization rule.

## 4. Passwords and abuse controls

Usernames contain 3–100 ASCII characters, start with a letter or digit and otherwise permit letters, digits, `.`, `_` and `-`. They are lowercased with `Locale.ROOT` consistently for creation and login. Display names remain Unicode.

Passwords must contain at least **12 Unicode code points** and at most **72 UTF-8 bytes**. NUL and malformed surrogate sequences are rejected. Accepted password text is never trimmed, lowercased, normalized or truncated. The same bounds apply before verification. Stored application hashes use the complete versioned form `{bcrypt}` plus a BCrypt cost-12 hash with an encoder-generated salt.

Creation and change also compare against the vendored [offline common-password denylist](../backend/src/main/resources/security/README.md). Only that denylist comparison is case-insensitive; the accepted password itself is unchanged. This finite list is a common-password screen, not evidence that a password has never appeared in a breach. No submitted password is sent to an external checking service. Updating the vendored list remains an operator/release responsibility.

Five failed checks in a 15-minute observation window create a 15-minute account lock. Attempts during an active lock do not extend it. The next login after lock expiry clears the expired lock/window. Failed counters, lock events and audit events commit even though the HTTP response is `401`; the service returns transaction outcomes and throws failures only after commit. Existing authenticated sessions are not revoked merely because someone triggers login lockout.

| Limit | Current implementation |
|---|---|
| Login requests | 30/minute/source IP |
| Refresh requests | 120/minute/source IP and 30/minute/known family |
| CSRF bootstrap | 120/minute/source IP |
| All auth-route traffic | 1,200/minute across this node |
| Password change | 5/15 minutes/authenticated user |
| Expensive password work | Four workers, eight total admitted operations, at most 200 ms waiting for a worker |
| Rate-limit storage | At most 5,000 counters; full storage fails closed |
| CSRF-session storage | At most 1,024 active sessions, 30-minute idle expiry |

Source addresses come from the servlet request; forwarded headers are not trusted. The limits are in memory on one node and reset on restart, while account lockout is durable in MySQL. Shared-proxy traffic and hardware capacity still need operational tuning and load tests.

## 5. Credentials, keys and tokens

| Material | Where it exists and how it is handled |
|---|---|
| MySQL app/migration passwords | Existing database-account credentials supplied through masked local prompts and process environment; distinct from the ElectroMart Admin password |
| ElectroMart password | Transient input during bootstrap/login/change; only its versioned BCrypt hash is stored in `users.password_hash` |
| RSA private key | External PKCS8 PEM file with owner-restricted filesystem permissions; not in Git or MySQL |
| Trusted public keys | Configured SPKI PEM files loaded at startup; each key ID is the SHA-256 hex fingerprint of its DER encoding |
| Access JWT | Returned in JSON and presented in `Authorization: Bearer`; clients must keep it in memory and avoid persistent browser storage |
| Refresh credential | 32 random bytes encoded as unpadded base64url; raw value appears only in the refresh cookie and transient server processing; MySQL stores SHA-256 in `token_hash BINARY(32)` |
| CSRF token/context | Framework token in the server-side CSRF-only session; masked token returned to client memory; independent HttpOnly session cookie |
| Audit history | Actor/shop/family identifiers, fixed action/outcome/reason and correlation ID; no passwords, hashes, raw tokens, token digests, headers or request bodies |

The implementation uses Spring's JOSE integration with a fixed RS256 allowlist and `typ=at+jwt`. Required claims are exact `iss`/`aud`, decimal-string `sub` and `shop_id`, canonical UUID `sid` and `jti`, a nonnegative integral `security_version`, and `iat`, `nbf`, `exp`. Issue and not-before times must agree. Access expiry is the earlier of 15 minutes after issuance and the family deadline. JWT time tolerance is at most 30 seconds; the database session deadline gets no extra tolerance.

Unknown key IDs, unsupported algorithms, missing/malformed claims, external key URLs and embedded key/certificate headers are rejected. A key ID can only select an already loaded trusted key; it cannot select a file or URL. Missing, weak or mismatched signing keys fail startup. The signing-key pair is checked with both modulus comparison and a signing/verification probe. See [Spring JWT validation](https://docs.spring.io/spring-security/reference/servlet/oauth2/resource-server/jwt.html) for the underlying framework.

## 6. Refresh, reuse and revocation

The first refresh credential belongs to a session with an immutable seven-day absolute expiry. Refresh first locates its digest, then locks **user → session → presented token**, rechecking all relevant state. It permits exactly one live successor, stores that successor's digest, and marks the predecessor consumed/replaced in the same transaction. All descendants retain the original deadline. Cookie Max-Age is the remaining whole seconds, not a new seven-day period; a family with less than one second remaining cannot consume a credential and issue a successor.

Presenting a known consumed predecessor revokes the entire family and records reuse. That revocation commits before `401` is returned. There is no grace window or second successful successor: concurrent attempts with one predecessor can leave one initial success followed by family revocation for the replay. A lost refresh response can therefore require a fresh login. Clients must serialize auth operations and must not automatically retry uncertain refresh requests.

Logout revokes the cookie's family, including when the cookie contains a known consumed predecessor. Absent/unknown credentials still receive the same cleanup response. Exact public auth routes ignore bearer headers, allowing logout to work even when a caller also sends an expired access JWT. Logout-all and password change use only the validated bearer identity; both advance the user's security generation and revoke all their families. Password change also clears `must_change_password` and requires a new login.

A user with `must_change_password=true` may use `/me`, change-password and logout/logout-all. Refresh returns `403 PASSWORD_CHANGE_REQUIRED`; consumed-token reuse is processed first so that flag cannot suppress revocation. Staff provisioning and account-recovery commands are separate future work; first-Admin bootstrap is not a recovery endpoint.

## 7. CSRF, cookies and transport

Spring's `HttpSessionCsrfTokenRepository` stores the expected CSRF value. The matching XOR request handler produces and validates the masked representation returned by `/csrf`. The session never stores Spring's SecurityContext, grants access to business routes or persists to disk across server restart. A restart/expiry requires a new CSRF bootstrap without deleting the MySQL refresh family. See [Spring's synchronizer-token documentation](https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html).

Production cookie policy is:

| Cookie | Attributes |
|---|---|
| `refresh_token` | HttpOnly, Secure, SameSite=Strict, Path=/api/v1/auth, no Domain, Max-Age bounded by family expiry |
| `electromart_csrf_session` | HttpOnly, Secure, SameSite=Strict, Path=/api/v1/auth, no Domain, browser-session lifetime with 30-minute server idle expiry |

Cookie deletion uses the matching name/path/security attributes and `Max-Age=0`. Login success invalidates the CSRF cookie/context; logout, logout-all and password change clear both cookies. Refresh leaves the CSRF context intact.

Login/refresh/logout require an exact configured Origin tuple of scheme, host and port. When Origin is absent, the Referer's exact origin is checked. Missing, `null`, malformed or untrusted origin evidence is rejected, and `Sec-Fetch-Site: cross-site` is rejected. A missing/invalid CSRF context returns `403 CSRF_INVALID` before credential work.

The explicit `local` profile permits HTTP cookies without Secure only with `server.address=127.0.0.1` and a configured loopback HTTP origin. The local launcher selects `http://localhost:8080`; this profile is for dummy-data development. Default/nonlocal configuration requires a configured HTTPS origin and Secure cookies. It does not provision TLS itself.

**There is no cross-origin CORS support in this milestone.** The implemented Angular development proxy forwards `/api/**` from `http://localhost:4200` to loopback Spring Boot. Run the backend launcher with `-BrowserOrigin 'http://localhost:4200'`; its earlier origin 8080 default is preserved. Production still requires a same-origin HTTPS reverse proxy. Configuring a different allowed Origin only changes the origin check; it does not enable browser CORS or preflight handling. Do not work around this boundary with permissive browser flags or wildcard origins.

## 8. First Admin and signing-key lifecycle

[ElectroMartApplication](../backend/src/main/java/com/electromart/ElectroMartApplication.java) handles explicit maintenance modes separately. Key generation runs before Spring; bootstrap and migrate run with `WebApplicationType.NONE`. There is no HTTP bootstrap route, seed password or default application user.

The [bootstrap launcher](../backend/scripts/bootstrap-admin.ps1) uses masked Admin and database password prompts, confirms the Admin password and asks for display/shop details. It passes transient process environment values and restores the prior environment after completion. The [maintenance runner](../backend/src/main/java/com/electromart/maintenance/MaintenanceRunner.java) uses the separate Flyway/migration identity. `BootstrapService` locks the seeded ADMIN role row first, then user rows in ID order, checks that no administrator exists, establishes the single shop, creates the user/role assignment and writes an audit event in one transaction. An existing administrator closes bootstrap, including an inactive administrator; forgotten-password recovery is not implemented by rerunning it.

The local signing-key directory defaults to `%LOCALAPPDATA%\ElectroMart\secrets`, outside the repository. Files are `private.pem` and `public.pem`. The launcher rejects a key directory inside the repository. The key tool generates RSA 3072, restricts directory/file permissions, coordinates generation with a file lock, preserves complete existing pairs and rejects incomplete or nonregular target files. Normal startup validates the pair rather than replacing it.

| Environment setting | Purpose |
|---|---|
| `ELECTROMART_JWT_PRIVATE_KEY` | Active private PEM file |
| `ELECTROMART_JWT_PUBLIC_KEY` | Matching active public PEM file |
| `ELECTROMART_JWT_VERIFICATION_KEYS` | Optional comma-separated additional public-key paths for an operator-managed rotation overlap |
| `ELECTROMART_AUTH_ISSUER` | Exact environment-specific issuer; local launcher uses `urn:electromart:local` |
| `ELECTROMART_ALLOWED_ORIGIN` | Exact trusted browser origin |

Keys are loaded at startup, not hot-reloaded. For planned rotation, generate a new pair in a separate protected directory, distribute its public key through the additional verification-key configuration, restart, then switch the active pair while retaining the old public key. Remove the old public key after the final old-key access token's 15-minute lifetime plus 30-second tolerance, and restart again. Key compromise requires immediate removal of trust and session revocation rather than normal overlap. Operator key inventory, rotation audit and incident procedures still require deployment work.

Runtime database privileges are extended by [enable-auth-local.sql](../database/enable-auth-local.sql): UPDATE on users; INSERT/UPDATE on sessions and refresh tokens; INSERT on audit history, in addition to the foundation's SELECT grants. Runtime user/role/shop creation, schema changes and audit UPDATE/DELETE are not granted. [V3 and the catalogue grant script](../database/enable-catalog-local.sql) separately add catalogue metadata writes and UPDATE on the constant coordination table; they do not grant shop/role edits. V4 and [the pricing grant script](../database/enable-pricing-local.sql) add INSERT-only price history and INSERT/UPDATE barcode allocations. Trade reads/writes share the catalogue coordination fence and reauthenticate within their transaction. Applied V1–V3 migrations stay unchanged. The development launcher still supplies both app and Flyway credentials to its process; production must use a separately controlled migration process and secret delivery.

## 9. Safe local verification

After completing the upgrade/bootstrap instructions and starting the local backend, open a second PowerShell window in `backend` and run:

```powershell
.\scripts\test-auth-local.ps1
```

The [smoke script](../backend/scripts/test-auth-local.ps1) asks for the **ElectroMart Admin** username/password through an interactive masked password prompt. These are distinct from MySQL account credentials. It keeps cookies and access values in memory, verifies login and `/me`, bootstraps fresh CSRF after login, refreshes, logs out and checks that the old access token receives `401`. It prints pass/fail descriptions rather than credentials. Its cleanup attempts server logout if a later step fails, and it reports when logout could not be confirmed. Do not share password, token, Cookie or Set-Cookie values when reporting failures.

The ordinary build covers password policy, JWT/configuration, signing-key handling, HTTP/security boundaries and catalogue input validation. The exact executed counts belong to the matching commit's CI result. The [POM](../backend/pom.xml) starts Mockito's agent explicitly for test JVMs, avoiding dynamic self-attachment on Java 21; see [Mockito's Java 21 instrumentation guidance](https://javadoc.io/doc/org.mockito/mockito-core/latest/org.mockito/org/mockito/Mockito.html).

The separate MySQL profile uses an explicitly disposable database named `electromart_test`. [DatabaseBootstrapIT](../backend/src/test/java/com/electromart/DatabaseBootstrapIT.java) covers migrations, constraints and runtime audit privileges. [AuthFlowIT](../backend/src/test/java/com/electromart/AuthFlowIT.java) exercises real HTTP/database login, lockout, token digests, concurrent refresh, committed reuse revocation, temporary-password restrictions, current-state revocation and concurrent bootstrap. [CatalogFlowIT](../backend/src/test/java/com/electromart/CatalogFlowIT.java) adds real catalogue HTTP/database authorization, integrity and concurrency coverage. [TradeFlowIT](../backend/src/test/java/com/electromart/TradeFlowIT.java) adds price/barcode authorization, consistency and lifecycle coverage. All four integration classes are required by the [Backend CI workflow](../.github/workflows/backend-ci.yml); a passing ordinary build alone does not establish their result. Inspect the matching commit's [CI run and test counts](https://github.com/ravi10299/ElectroMart/actions) for execution evidence. The Windows job separately verifies signing-key generation/permissions and parses the PowerShell launchers.

## 10. Implemented Angular client

The [frontend](../frontend/README.md) uses Angular 21, Angular Material, standalone components, reactive forms and lazy routes. `AuthService` holds account state in Angular signals and keeps access/CSRF values in private memory. It creates an internal `HttpClient` from `HttpBackend` for auth calls so those calls cannot recursively enter the refresh interceptor. Angular's default cookie-reading XSRF interceptor is disabled; the custom synchronizer header comes from the server's `/csrf` response.

| Component | Source and responsibility |
|---|---|
| Authentication state | [AuthService](../frontend/src/app/core/auth/auth.service.ts): one startup restoration, login, refresh, current account, cleanup, logout-all and password change |
| Browser coordination | [AuthCoordinator](../frontend/src/app/core/auth/auth-coordinator.ts): same-origin Web Lock held through auth responses; BroadcastChannel logout/account-change signals |
| Bearer boundary | [authInterceptor](../frontend/src/app/core/auth/auth.interceptor.ts): exact-origin `/api/v1/` requests only, with a single eligible read retry |
| Navigation | [guards](../frontend/src/app/core/auth/auth.guards.ts) and [routes](../frontend/src/app/app.routes.ts): authenticated account and forced-password navigation |
| Forms | [login](../frontend/src/app/features/auth/login.component.ts) and [password change](../frontend/src/app/features/auth/change-password.component.ts): masked inputs, safe error messages, submit/reset and Unicode/byte validation |
| Account workspace | [AccountComponent](../frontend/src/app/features/account/account.component.ts): actual `/me` data and session/security actions |

### Login and page restoration

On initial navigation the client gets CSRF and attempts one refresh. A missing or expired session leads to the login form. A successful refresh supplies access credentials in memory, then `/me` supplies the authoritative current account. Concurrent startup/guard callers share the same initialization promise and simultaneous unauthorized reads share one refresh promise.

Password login acquires the browser auth lock, obtains CSRF when needed, sends the credentials and receives the HttpOnly refresh cookie. After success it discards its old CSRF value because the server invalidated that CSRF session, stores the access value in memory, and loads `/me`. A restricted account goes directly to password change. A valid existing browser session yields `409 AUTH_SESSION_EXISTS`; the screen offers explicit session continuation or sign-out before another account login.

Access/CSRF values never enter localStorage, sessionStorage, IndexedDB, URLs, service-worker caches or broadcasts. Passwords are not stored in application configuration or persisted state. Login passwords clear after every submission; password-change values clear after success or form destruction and remain only in the live form after a failed attempt so they can be corrected. The browser client contains no database credentials, signing key, sample login account or third-party script. Account names, roles, shop IDs and permissions come from `/me`; a route guard is navigation assistance, not permission enforcement.

### Concurrency and error recovery

`AuthCoordinator` serializes cookie-changing login/refresh/logout operations under the same browser lock. It broadcasts only event types and a cleanup-required flag, without user identities or tokens. Every logout/account-change invalidates a client generation; a late response from the previous generation cannot restore that page's authentication. A successful refresh in one tab does not broadcast a credential to another tab. Each tab obtains its own in-memory access value through the next serialized operation.

This implementation requires Web Locks and BroadcastChannel on a secure browser context. When either capability is unavailable, authentication is blocked with a clear message. It does not implement the optional single-tab fallback described in the target policy. Current supported browsers can use HTTP localhost for development; LAN use requires trusted HTTPS.

The interceptor matches a parsed URL's exact origin and `/api/v1/` path before attaching the bearer value. It ignores public auth routes and external requests. An eligible GET/HEAD receiving 401 can refresh and retry once; a second 401 ends the local authenticated state. It does not refresh on permission 403 or availability 503, and never automatically replays writes. A late401 for a previous access value reuses an already-renewed value instead of rotating again.

Cookie requests can retry once only after `403 CSRF_INVALID`, which is known to precede server side effects. A timeout/network failure has unknown outcome and cannot trigger automatic refresh replay. The UI reports uncertainty and requires explicit session cleanup when needed. A server503 is displayed as an availability failure. Safe messages are selected from known error codes; raw HTTP bodies, request URLs and arbitrary server strings are not displayed or logged.

Logout clears local access/account memory immediately and notifies other tabs. The HTTP operation then confirms server revocation and cookie expiry. If that confirmation fails, the login screen explains that server logout is unconfirmed and offers cleanup after reconnection. Logout-all and successful password change revoke all sessions through their bearer-authenticated server endpoints; password change requires a fresh login. Forced-password restoration cleans up the old cookie before requesting that login, avoiding an existing-session409 loop.

### Browser verification

[Frontend CI](../.github/workflows/frontend-ci.yml) runs client unit tests, production compilation, E2E type checking and dependency auditing. Browser fixture tests explicitly emulate uncommon failures; they do not prove database behavior. A separate real-backend project starts packaged Spring Boot plus disposable MySQL 8.0.40, provisions a fixture Admin through the actual maintenance command, then tests browser login, account loading, reload restoration, cross-tab logout and old-token 401. Inspect the matching commit's Actions run for execution evidence. Traces, videos and automatic screenshots are disabled for auth tests to avoid retaining request credentials or tokens.

## 11. Remaining boundaries

- Angular business screens, Hindi localization, POS/printing and full browser/deployment acceptance remain planned. The implemented account workspace contains no financial metrics or functioning business module links.
- Staff creation, activation/role-management APIs, forgotten-password recovery and all shop business APIs remain unavailable. Business row ownership, field projections and transaction-level authorization must be implemented with those APIs.
- No scheduled expiry purge for refresh/session rows is implemented. Consumed digests must remain until family expiry to recognize replay; retention cleanup must respect successor foreign keys and preserve required audit records.
- Trusted LAN HTTPS, reverse-proxy/CSP configuration, production secret delivery, password-cost benchmarking, rate-limit tuning, multi-node limits and operational logging/alerts require deployment work. Frontend npm auditing is automated; wider release scanning and the documented moderate CLI dependency advisory still need follow-up.
- Denylist refresh, key-rotation exercises, audited recovery, encrypted backup/restore and retention procedures remain operational requirements. The current code does not establish completion of the full security checklist.
