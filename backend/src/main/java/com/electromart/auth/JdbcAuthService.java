package com.electromart.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Authoritative MySQL authentication state. All credential/security mutations
 * lock user -> session -> token. Failures that modify security state are returned
 * from the transaction and thrown only after its commit has succeeded.
 */
@Service
public class JdbcAuthService implements AuthOperations {
    private static final Duration SESSION_LIFETIME = Duration.ofDays(7);
    private static final Duration FAILURE_WINDOW = Duration.ofMinutes(15);
    private static final Duration LOCK_DURATION = Duration.ofMinutes(15);
    private static final String DUMMY_INPUT = "not-a-real-password";
    private static final Pattern REFRESH_FORMAT = Pattern.compile("[A-Za-z0-9_-]{43}");
    private static final Pattern CORRELATION_FORMAT = Pattern.compile("[A-Za-z0-9-]{1,100}");
    private static final Set<String> ROLES = Set.of("ADMIN", "MANAGER", "CASHIER");
    private static final String USER_COLUMNS = "id,username,password_hash,display_name,active,"
            + "security_version,failed_login_count,failed_window_started_at,locked_until,must_change_password";
    private static final String SESSION_COLUMNS = "id,family_id,user_id,shop_id,security_version,"
            + "created_at,expires_at,revoked_at";
    private static final String TOKEN_COLUMNS = "id,user_id,family_id,created_at,expires_at,"
            + "consumed_at,revoked_at,replaced_by_id";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final PasswordService passwords;
    private final AuthRateLimiter limits;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public JdbcAuthService(JdbcTemplate jdbc, PlatformTransactionManager transactionManager,
                          PasswordService passwords, AuthRateLimiter limits, Clock clock) {
        this.jdbc = jdbc;
        this.passwords = passwords;
        this.limits = limits;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
        // Current locking reads must observe a revocation committed by another request.
        this.transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.transaction.setTimeout(15);
    }

    @Override
    public SessionCredentials login(String username, String password, String existingRefresh,
                                    String correlationId) {
        // A predecessor still identifies its active family. Logout can clear it
        // after a lost rotation response; login must not silently switch accounts.
        if (hasActiveRefreshFamily(existingRefresh)) {
            throw new AuthFailure(409, "AUTH_SESSION_EXISTS", "Log out of the current session first.");
        }
        final String canonical;
        try {
            canonical = PasswordService.canonicalUsername(username);
        }
        catch (AuthFailure invalidUsername) {
            return finish(runTransaction(() -> {
                dummyCheck(password);
                audit(null, null, null, "AUTH_LOGIN", "FAILURE", "INVALID_CREDENTIALS",
                        correlationId, now());
                return Outcome.failed(AuthFailure.invalidCredentials());
            }));
        }

        return finish(runTransaction(() -> {
            UserRow user = userByUsername(canonical, "FOR UPDATE");
            Instant checkedAt = now();
            if (user == null) {
                dummyCheck(password);
                audit(null, null, null, "AUTH_LOGIN", "FAILURE", "INVALID_CREDENTIALS",
                        correlationId, checkedAt);
                return Outcome.failed(AuthFailure.invalidCredentials());
            }

            if (user.lockedUntil() != null && !user.lockedUntil().isAfter(checkedAt)) {
                clearFailures(user.id(), checkedAt);
                audit(user.id(), null, null, "AUTH_ACCOUNT_UNLOCKED", "SUCCESS", "LOCK_EXPIRED",
                        correlationId, checkedAt);
                user = user.withClearedFailures();
            }
            if (!user.active() || (user.lockedUntil() != null && user.lockedUntil().isAfter(checkedAt))) {
                dummyCheck(password);
                audit(user.id(), null, null, "AUTH_LOGIN", "FAILURE", "INVALID_CREDENTIALS",
                        correlationId, checkedAt);
                return Outcome.failed(AuthFailure.invalidCredentials());
            }

            boolean matches = false;
            if (passwords.acceptableForVerification(password)) {
                matches = passwords.matches(password, user.passwordHash());
            }
            else {
                dummyCheck(password);
            }
            checkedAt = now();
            if (!matches) {
                recordPasswordFailure(user, checkedAt, correlationId);
                return Outcome.failed(AuthFailure.invalidCredentials());
            }

            RoleState role = roleState(user.id());
            if (role == null) {
                audit(user.id(), null, null, "AUTH_LOGIN", "FAILURE", "INVALID_CREDENTIALS",
                        correlationId, checkedAt);
                return Outcome.failed(AuthFailure.invalidCredentials());
            }
            long shopId = onlyShop();
            clearFailures(user.id(), checkedAt);
            String family = UUID.randomUUID().toString();
            Instant expiresAt = checkedAt.plus(SESSION_LIFETIME);
            long sessionId = insert("INSERT INTO auth_sessions "
                            + "(family_id,user_id,shop_id,security_version,created_at,expires_at) VALUES (?,?,?,?,?,?)",
                    family, user.id(), shopId, user.securityVersion(), timestamp(checkedAt), timestamp(expiresAt));
            String refresh = newRefreshValue();
            insertRefresh(user.id(), family, refresh, checkedAt, expiresAt);
            SessionRow session = new SessionRow(sessionId, family, user.id(), shopId,
                    user.securityVersion(), checkedAt, expiresAt, null);
            audit(user.id(), shopId, session, "AUTH_LOGIN", "SUCCESS", "PASSWORD_VERIFIED",
                    correlationId, checkedAt);
            return Outcome.success(new SessionCredentials(principal(user, session, role), refresh));
        }));
    }

    @Override
    public SessionCredentials refresh(String refreshToken, String correlationId) {
        TokenLocator locator = locate(refreshToken);
        if (locator == null) throw AuthFailure.unauthenticated();
        limits.check("refresh-family", locator.familyId(), 30, Duration.ofMinutes(1));
        return finish(runTransaction(() -> {
            UserRow user = userById(locator.userId(), "FOR UPDATE");
            SessionRow session = sessionByFamily(locator.familyId(), "FOR UPDATE");
            TokenRow token = tokenById(locator.id(), "FOR UPDATE");
            Instant checkedAt = now();
            if (!belongsTogether(user, session, token)) return Outcome.failed(AuthFailure.unauthenticated());

            // A consumed credential is replay, even for a user currently forced
            // to change their password. Commit the family revocation before401.
            if (token.consumedAt() != null || token.replacedById() != null) {
                revokeFamily(session, checkedAt, "REFRESH_REUSE");
                audit(user.id(), session.shopId(), session, "AUTH_REFRESH_REUSE", "DENIED", "TOKEN_REUSED",
                        correlationId, checkedAt);
                return Outcome.failed(AuthFailure.unauthenticated());
            }
            if (!eligible(user, session, checkedAt) || token.revokedAt() != null
                    || !token.expiresAt().isAfter(checkedAt) || token.expiresAt().isAfter(session.expiresAt())
                    || Duration.between(checkedAt, session.expiresAt()).getSeconds() < 1) {
                return Outcome.failed(AuthFailure.unauthenticated());
            }
            if (user.mustChangePassword()) {
                return Outcome.failed(new AuthFailure(403, "PASSWORD_CHANGE_REQUIRED",
                        "Change your password before continuing."));
            }
            RoleState role = roleState(user.id());
            if (role == null || onlyShop() != session.shopId()) return Outcome.failed(AuthFailure.unauthenticated());
            Integer liveTokens = jdbc.queryForObject("SELECT COUNT(*) FROM refresh_tokens "
                            + "WHERE family_id=? AND consumed_at IS NULL AND revoked_at IS NULL AND expires_at>?",
                    Integer.class, session.familyId(), timestamp(checkedAt));
            if (liveTokens == null || liveTokens != 1) {
                revokeFamily(session, checkedAt, "INCONSISTENT_TOKEN_STATE");
                audit(user.id(), session.shopId(), session, "AUTH_REFRESH_REJECTED", "DENIED",
                        "INCONSISTENT_TOKEN_STATE", correlationId, checkedAt);
                return Outcome.failed(AuthFailure.unauthenticated());
            }

            String successor = newRefreshValue();
            long successorId = insertRefresh(user.id(), session.familyId(), successor,
                    checkedAt, session.expiresAt());
            jdbc.update("UPDATE refresh_tokens SET consumed_at=?,replaced_by_id=? WHERE id=?",
                    timestamp(atLeast(checkedAt, token.createdAt())), successorId, token.id());
            audit(user.id(), session.shopId(), session, "AUTH_REFRESH", "SUCCESS", "TOKEN_ROTATED",
                    correlationId, checkedAt);
            return Outcome.success(new SessionCredentials(principal(user, session, role), successor));
        }));
    }

    @Override
    public void logout(String refreshToken, String correlationId) {
        TokenLocator locator = locate(refreshToken);
        finish(runTransaction(() -> {
            if (locator == null) {
                audit(null, null, null, "AUTH_LOGOUT", "SUCCESS", "NO_ACTIVE_SESSION", correlationId, now());
                return Outcome.success(null);
            }
            UserRow user = userById(locator.userId(), "FOR UPDATE");
            SessionRow session = sessionByFamily(locator.familyId(), "FOR UPDATE");
            TokenRow token = tokenById(locator.id(), "FOR UPDATE");
            if (belongsTogether(user, session, token)) {
                Instant checkedAt = now();
                revokeFamily(session, checkedAt, "LOGOUT");
                audit(user.id(), session.shopId(), session, "AUTH_LOGOUT", "SUCCESS", "SESSION_CLEARED",
                        correlationId, checkedAt);
            }
            return Outcome.success(null);
        }));
    }

    @Override
    public AuthPrincipal authenticate(long userId, String sessionId, long shopId, long securityVersion) {
        if (userId <= 0 || shopId <= 0 || securityVersion < 0 || !isUuid(sessionId)) {
            throw AuthFailure.unauthenticated();
        }
        return finish(runTransaction(() -> {
            // Shared locks make this an internally consistent authorization
            // decision. Business writes must repeat these checks in their transaction.
            UserRow user = userById(userId, "FOR SHARE");
            SessionRow session = sessionByFamily(sessionId, "FOR SHARE");
            if (!eligible(user, session, now()) || session.shopId() != shopId
                    || user.securityVersion() != securityVersion || onlyShop() != shopId) {
                return Outcome.failed(AuthFailure.unauthenticated());
            }
            RoleState role = roleState(user.id());
            return role == null ? Outcome.failed(AuthFailure.unauthenticated())
                    : Outcome.success(principal(user, session, role));
        }));
    }

    @Override
    public void logoutAll(AuthPrincipal principal, String correlationId) {
        finish(runTransaction(() -> {
            UserRow user = userById(principal.userId(), "FOR UPDATE");
            List<SessionRow> sessions = lockUserSessions(principal.userId());
            SessionRow current = currentSession(sessions, principal.sessionId());
            Instant checkedAt = now();
            if (!matchesPrincipal(user, current, principal, checkedAt)) {
                return Outcome.failed(AuthFailure.unauthenticated());
            }
            advanceSecurityVersion(user.id(), checkedAt);
            for (SessionRow session : sessions) revokeFamily(session, checkedAt, "LOGOUT_ALL");
            audit(user.id(), current.shopId(), current, "AUTH_LOGOUT_ALL", "SUCCESS", "ALL_SESSIONS_REVOKED",
                    correlationId, checkedAt);
            return Outcome.success(null);
        }));
    }

    @Override
    public void changePassword(AuthPrincipal principal, String currentPassword, String newPassword,
                               String correlationId) {
        limits.check("password-change", Long.toString(principal.userId()), 5, Duration.ofMinutes(15));
        passwords.validateNewPassword(newPassword);
        finish(runTransaction(() -> {
            UserRow user = userById(principal.userId(), "FOR UPDATE");
            List<SessionRow> sessions = lockUserSessions(principal.userId());
            SessionRow current = currentSession(sessions, principal.sessionId());
            Instant checkedAt = now();
            if (!matchesPrincipal(user, current, principal, checkedAt)) {
                return Outcome.failed(AuthFailure.unauthenticated());
            }
            boolean verified = false;
            if (passwords.acceptableForVerification(currentPassword)) {
                verified = passwords.matches(currentPassword, user.passwordHash());
            }
            else {
                dummyCheck(currentPassword);
            }
            if (!verified) {
                audit(user.id(), current.shopId(), current, "AUTH_PASSWORD_CHANGE", "FAILURE",
                        "CURRENT_PASSWORD_INVALID", correlationId, checkedAt);
                return Outcome.failed(AuthFailure.invalidCredentials());
            }
            String hash = passwords.encode(newPassword);
            checkedAt = now();
            jdbc.update("UPDATE users SET password_hash=?,must_change_password=FALSE,"
                            + "security_version=security_version+1,version=version+1,"
                            + "failed_login_count=0,failed_window_started_at=NULL,locked_until=NULL,"
                            + "updated_at=?,updated_by=? WHERE id=?",
                    hash, timestamp(checkedAt), user.id(), user.id());
            for (SessionRow session : sessions) revokeFamily(session, checkedAt, "PASSWORD_CHANGED");
            audit(user.id(), current.shopId(), current, "AUTH_PASSWORD_CHANGE", "SUCCESS", "PASSWORD_CHANGED",
                    correlationId, checkedAt);
            return Outcome.success(null);
        }));
    }

    private boolean hasActiveRefreshFamily(String refresh) {
        byte[] digest = digest(refresh);
        if (digest == null) return false;
        try {
            Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM refresh_tokens t "
                            + "JOIN auth_sessions s ON s.family_id=t.family_id AND s.user_id=t.user_id "
                            + "JOIN users u ON u.id=s.user_id "
                            + "WHERE t.token_hash=? AND t.revoked_at IS NULL AND t.expires_at>? "
                            + "AND s.revoked_at IS NULL AND s.expires_at>? AND t.expires_at<=s.expires_at "
                            + "AND u.active=TRUE AND u.security_version=s.security_version",
                    Integer.class, digest, timestamp(now()), timestamp(now()));
            return count != null && count > 0;
        }
        catch (DataAccessException unavailable) { throw AuthFailure.unavailable(); }
    }

    private TokenLocator locate(String refresh) {
        byte[] digest = digest(refresh);
        if (digest == null) return null;
        try {
            return first(jdbc.query("SELECT id,user_id,family_id FROM refresh_tokens WHERE token_hash=?",
                    (rs, row) -> new TokenLocator(rs.getLong("id"), rs.getLong("user_id"),
                            rs.getString("family_id")), digest));
        }
        catch (DataAccessException unavailable) { throw AuthFailure.unavailable(); }
    }

    private void recordPasswordFailure(UserRow user, Instant checkedAt, String correlationId) {
        Instant window = user.failedWindowStartedAt();
        int previous = user.failedLoginCount();
        if (window == null || window.isAfter(checkedAt) || !window.plus(FAILURE_WINDOW).isAfter(checkedAt)) {
            window = checkedAt;
            previous = 0;
        }
        int failures = Math.min(5, previous + 1);
        Instant lockedUntil = failures == 5 ? checkedAt.plus(LOCK_DURATION) : null;
        jdbc.update("UPDATE users SET failed_login_count=?,failed_window_started_at=?,locked_until=?,"
                        + "updated_at=?,version=version+1 WHERE id=?",
                failures, timestamp(window), timestamp(lockedUntil), timestamp(checkedAt), user.id());
        audit(user.id(), null, null, "AUTH_LOGIN", "FAILURE", "INVALID_CREDENTIALS", correlationId, checkedAt);
        if (lockedUntil != null) {
            audit(user.id(), null, null, "AUTH_ACCOUNT_LOCKED", "SUCCESS", "FAILURE_THRESHOLD",
                    correlationId, checkedAt);
        }
    }

    private void clearFailures(long userId, Instant checkedAt) {
        jdbc.update("UPDATE users SET failed_login_count=0,failed_window_started_at=NULL,locked_until=NULL,"
                + "updated_at=?,version=version+1 WHERE id=?", timestamp(checkedAt), userId);
    }

    private void advanceSecurityVersion(long userId, Instant checkedAt) {
        jdbc.update("UPDATE users SET security_version=security_version+1,version=version+1,updated_at=? "
                + "WHERE id=?", timestamp(checkedAt), userId);
    }

    private void revokeFamily(SessionRow session, Instant checkedAt, String reason) {
        jdbc.update("UPDATE auth_sessions SET revoked_at=?,revocation_reason=? "
                        + "WHERE id=? AND revoked_at IS NULL",
                timestamp(atLeast(checkedAt, session.createdAt())), reason, session.id());
        jdbc.update("UPDATE refresh_tokens SET revoked_at=GREATEST(created_at,?) "
                        + "WHERE family_id=? AND revoked_at IS NULL",
                timestamp(checkedAt), session.familyId());
    }

    private List<SessionRow> lockUserSessions(long userId) {
        // The locked user excludes new logins/rotations for this user. Acquire
        // each session by its primary key so physical lock order is stable.
        List<Long> ids = jdbc.queryForList("SELECT id FROM auth_sessions WHERE user_id=? ORDER BY id",
                Long.class, userId);
        return ids.stream().map(id -> first(jdbc.query("SELECT " + SESSION_COLUMNS
                + " FROM auth_sessions WHERE id=? FOR UPDATE", SESSION_MAPPER, id))).toList();
    }

    private UserRow userByUsername(String username, String lock) {
        return first(jdbc.query("SELECT " + USER_COLUMNS + " FROM users WHERE username=? " + lock,
                USER_MAPPER, username));
    }

    private UserRow userById(long id, String lock) {
        return first(jdbc.query("SELECT " + USER_COLUMNS + " FROM users WHERE id=? " + lock, USER_MAPPER, id));
    }

    private SessionRow sessionByFamily(String family, String lock) {
        return first(jdbc.query("SELECT " + SESSION_COLUMNS + " FROM auth_sessions WHERE family_id=? " + lock,
                SESSION_MAPPER, family));
    }

    private TokenRow tokenById(long id, String lock) {
        return first(jdbc.query("SELECT " + TOKEN_COLUMNS + " FROM refresh_tokens WHERE id=? " + lock,
                TOKEN_MAPPER, id));
    }

    private long onlyShop() {
        List<Long> ids = jdbc.queryForList("SELECT id FROM shops ORDER BY id LIMIT 2", Long.class);
        if (ids.size() != 1) throw AuthFailure.unavailable();
        return ids.getFirst();
    }

    private RoleState roleState(long userId) {
        List<String> roles = jdbc.queryForList("SELECT r.code FROM roles r "
                + "JOIN user_roles ur ON ur.role_id=r.id WHERE ur.user_id=?", String.class, userId);
        if (roles.size() != 1 || !ROLES.contains(roles.getFirst())) return null;
        List<String> permissions = jdbc.queryForList("SELECT DISTINCT p.code FROM permissions p "
                        + "JOIN role_permissions rp ON rp.permission_id=p.id "
                        + "JOIN user_roles ur ON ur.role_id=rp.role_id WHERE ur.user_id=? ORDER BY p.code",
                String.class, userId);
        return new RoleState(roles.getFirst(), permissions);
    }

    private long insertRefresh(long userId, String family, String refresh, Instant createdAt, Instant expiresAt) {
        return insert("INSERT INTO refresh_tokens (user_id,token_hash,family_id,created_at,expires_at) "
                + "VALUES (?,?,?,?,?)", userId, digest(refresh), family, timestamp(createdAt), timestamp(expiresAt));
    }

    private long insert(String sql, Object... arguments) {
        GeneratedKeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < arguments.length; i++) statement.setObject(i + 1, arguments[i]);
            return statement;
        }, keys);
        Number key = keys.getKey();
        if (key == null) throw AuthFailure.unavailable();
        return key.longValue();
    }

    private void audit(Long actor, Long shop, SessionRow session, String action, String outcome,
                       String reason, String correlationId, Instant occurredAt) {
        // All actions/reasons are fixed call-site constants; no input, hashes,
        // headers or raw credential material enters audit details.
        String correlation = correlationId != null && CORRELATION_FORMAT.matcher(correlationId).matches()
                ? correlationId : UUID.randomUUID().toString();
        jdbc.update("INSERT INTO audit_logs (shop_id,actor_id,action,outcome,entity_type,entity_id,"
                        + "correlation_id,session_family_id,details,occurred_at) VALUES (?,?,?,?,?,?,?,?,?,?)",
                shop, actor, action, outcome, session == null ? "USER" : "AUTH_SESSION",
                session == null ? actor : Long.valueOf(session.id()), correlation,
                session == null ? null : session.familyId(), "{\"reason\":\"" + reason + "\"}", timestamp(occurredAt));
    }

    private <T> Outcome<T> runTransaction(Supplier<Outcome<T>> operation) {
        try {
            Outcome<T> result = transaction.execute(status -> operation.get());
            if (result == null) throw AuthFailure.unavailable();
            return result;
        }
        catch (DataAccessException | TransactionException unavailable) {
            // Do not expose SQL, bound arguments or connection details.
            throw AuthFailure.unavailable();
        }
    }

    private static <T> T finish(Outcome<T> outcome) {
        if (outcome.failure() != null) throw outcome.failure();
        return outcome.value();
    }

    private void dummyCheck(String supplied) {
        passwords.dummyCheck(passwords.acceptableForVerification(supplied) ? supplied : DUMMY_INPUT);
    }

    private String newRefreshValue() {
        byte[] entropy = new byte[32];
        random.nextBytes(entropy);
        try { return Base64.getUrlEncoder().withoutPadding().encodeToString(entropy); }
        finally { Arrays.fill(entropy, (byte) 0); }
    }

    private static byte[] digest(String refresh) {
        if (refresh == null || !REFRESH_FORMAT.matcher(refresh).matches()) return null;
        try { return MessageDigest.getInstance("SHA-256").digest(refresh.getBytes(StandardCharsets.US_ASCII)); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException("SHA-256 is unavailable."); }
    }

    private Instant now() { return clock.instant().truncatedTo(ChronoUnit.MICROS); }
    private static Timestamp timestamp(Instant instant) { return instant == null ? null : Timestamp.from(instant); }
    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
    private static <T> T first(List<T> values) { return values.isEmpty() ? null : values.getFirst(); }
    private static Instant atLeast(Instant instant, Instant floor) { return instant.isBefore(floor) ? floor : instant; }
    private static boolean isUuid(String value) {
        if (value == null || value.length() != 36) return false;
        try { return UUID.fromString(value).toString().equals(value); }
        catch (IllegalArgumentException invalid) { return false; }
    }
    private static boolean belongsTogether(UserRow user, SessionRow session, TokenRow token) {
        return user != null && session != null && token != null && user.id() == session.userId()
                && token.userId() == user.id() && session.familyId().equals(token.familyId());
    }
    private static boolean eligible(UserRow user, SessionRow session, Instant checkedAt) {
        return user != null && session != null && user.id() == session.userId() && user.active()
                && session.revokedAt() == null && session.expiresAt().isAfter(checkedAt)
                && user.securityVersion() == session.securityVersion();
    }
    private static boolean matchesPrincipal(UserRow user, SessionRow session, AuthPrincipal principal,
                                            Instant checkedAt) {
        return eligible(user, session, checkedAt) && principal.userId() == user.id()
                && principal.shopId() == session.shopId() && principal.securityVersion() == user.securityVersion();
    }
    private static SessionRow currentSession(List<SessionRow> sessions, String family) {
        return sessions.stream().filter(session -> session.familyId().equals(family)).findFirst().orElse(null);
    }
    private static AuthPrincipal principal(UserRow user, SessionRow session, RoleState role) {
        return new AuthPrincipal(user.id(), user.username(), user.displayName(), session.shopId(),
                role.code(), role.permissions(), user.mustChangePassword(), user.securityVersion(),
                session.familyId(), session.expiresAt());
    }

    private static final RowMapper<UserRow> USER_MAPPER = (rs, row) -> new UserRow(rs.getLong("id"),
            rs.getString("username"), rs.getString("password_hash"), rs.getString("display_name"),
            rs.getBoolean("active"), rs.getLong("security_version"), rs.getInt("failed_login_count"),
            instant(rs, "failed_window_started_at"), instant(rs, "locked_until"), rs.getBoolean("must_change_password"));
    private static final RowMapper<SessionRow> SESSION_MAPPER = (rs, row) -> new SessionRow(rs.getLong("id"),
            rs.getString("family_id"), rs.getLong("user_id"), rs.getLong("shop_id"),
            rs.getLong("security_version"), instant(rs, "created_at"), instant(rs, "expires_at"),
            instant(rs, "revoked_at"));
    private static final RowMapper<TokenRow> TOKEN_MAPPER = (rs, row) -> new TokenRow(rs.getLong("id"),
            rs.getLong("user_id"), rs.getString("family_id"), instant(rs, "created_at"),
            instant(rs, "expires_at"), instant(rs, "consumed_at"), instant(rs, "revoked_at"),
            rs.getObject("replaced_by_id", Long.class));

    private record UserRow(long id, String username, String passwordHash, String displayName, boolean active,
                           long securityVersion, int failedLoginCount, Instant failedWindowStartedAt,
                           Instant lockedUntil, boolean mustChangePassword) {
        UserRow withClearedFailures() {
            return new UserRow(id, username, passwordHash, displayName, active, securityVersion,
                    0, null, null, mustChangePassword);
        }
        @Override public String toString() { return "UserRow[redacted]"; }
    }
    private record SessionRow(long id, String familyId, long userId, long shopId, long securityVersion,
                              Instant createdAt, Instant expiresAt, Instant revokedAt) { }
    private record TokenLocator(long id, long userId, String familyId) { }
    private record TokenRow(long id, long userId, String familyId, Instant createdAt, Instant expiresAt,
                            Instant consumedAt, Instant revokedAt, Long replacedById) { }
    private record RoleState(String code, List<String> permissions) { }
    private record Outcome<T>(T value, AuthFailure failure) {
        static <T> Outcome<T> success(T value) { return new Outcome<>(value, null); }
        static <T> Outcome<T> failed(AuthFailure failure) { return new Outcome<>(null, failure); }
        @Override public String toString() { return "AuthOutcome[redacted]"; }
    }
}
