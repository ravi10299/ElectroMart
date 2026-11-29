package com.electromart;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import com.electromart.auth.AuthFailure;
import com.electromart.auth.PasswordService;
import com.electromart.maintenance.BootstrapService;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

/** Real HTTP and MySQL auth checks; run only with the explicit mysql-it profile. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("local")
class AuthFlowIT {
    // Disposable test credentials only; never deployment defaults.
    private static final String USERNAME = "auth_fixture";
    private static final String PASSWORD = "Harbor!Copper!7Qv6#";
    private static final String NEW_PASSWORD = "Cobalt!Relay!9Mz4#";
    private static final String WRONG_PASSWORD = "Wrong!Fixture!0Xx8#";
    private static final String REFRESH = "refresh_token";
    private static final String CSRF_COOKIE = "electromart_csrf_session";

    @Autowired Flyway flyway;
    @Autowired ObjectMapper json;
    @Autowired PasswordService passwords;
    @Autowired Clock clock;
    @Value("${local.server.port}") int port;

    private JdbcTemplate maintenance;
    private BootstrapService bootstrap;

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        AuthTestSupport.configure(registry);
    }

    @BeforeEach
    void prepareEmptyDisposableIdentityStore() {
        maintenance = new JdbcTemplate(flyway.getConfiguration().getDataSource());
        bootstrap = new BootstrapService(flyway, passwords, clock);
        cleanupFixtures();
    }

    @AfterEach
    void leaveFoundationTablesEmpty() {
        cleanupFixtures();
    }

    private void cleanupFixtures() {
        // Preserve foreign-key checks and seed definitions. Self-referencing
        // refresh successors must be disconnected before deleting a chain.
        maintenance.update("DELETE FROM audit_logs");
        maintenance.update("UPDATE refresh_tokens SET consumed_at=NULL,replaced_by_id=NULL");
        maintenance.update("DELETE FROM refresh_tokens");
        maintenance.update("DELETE FROM auth_sessions");
        maintenance.update("DELETE FROM user_roles");
        maintenance.update("UPDATE shops SET created_by=NULL,updated_by=NULL");
        maintenance.update("UPDATE users SET created_by=NULL,updated_by=NULL");
        maintenance.update("DELETE FROM shops");
        maintenance.update("DELETE FROM users");
    }

    @Test
    void csrfAndOriginRejectBeforeCredentialsAndSessionNeverAuthenticates() throws Exception {
        fixture(false);
        Browser browser = new Browser();
        var absent = send(browser, "POST", "/auth/login", credentials(PASSWORD), null, false,
                AuthTestSupport.ORIGIN);
        assertStatus(absent, 403);
        assertThat(code(absent)).isEqualTo("CSRF_INVALID");
        csrf(browser);
        assertStatus(send(browser, "POST", "/auth/login", credentials(PASSWORD), null, true,
                "http://localhost:4200.attacker.example"), 403);
        assertStatus(send(browser, "POST", "/auth/login", credentials(PASSWORD), null, true, null), 403);
        assertThat(count("auth_sessions")).isZero();
        assertThat(maintenance.queryForObject("SELECT failed_login_count FROM users WHERE username=?",
                Integer.class, USERNAME)).isZero();

        String oldCsrfSession = cookie(browser, CSRF_COOKIE);
        String oldCsrfToken = browser.csrf;
        var response = send(browser, "POST", "/auth/login", credentials(PASSWORD), null, true,
                AuthTestSupport.ORIGIN);
        assertStatus(response, 200);
        String access = access(response);
        assertCookie(response, REFRESH, true);
        assertThat(json.readTree(response.body()).path("data").has("refreshToken")).isFalse();
        assertThat(response.body().contains(cookie(browser, REFRESH))).isFalse();
        assertThat(hasCookie(browser, CSRF_COOKIE)).isFalse();

        csrf(browser);
        assertThat(cookie(browser, CSRF_COOKIE).equals(oldCsrfSession)).isFalse();
        String currentCsrf = browser.csrf;
        browser.csrf = oldCsrfToken;
        assertStatus(send(browser, "POST", "/auth/refresh", null, null, true,
                AuthTestSupport.ORIGIN), 403);
        browser.csrf = currentCsrf;
        assertStatus(send(browser, "GET", "/auth/me", null, null, false, null), 401);
        var me = send(browser, "GET", "/auth/me", null, access, false, null);
        assertStatus(me, 200);
        assertThat(json.readTree(me.body()).path("data").path("username").asText()).isEqualTo(USERNAME);
        assertThat(json.readTree(me.body()).path("data").has("passwordHash")).isFalse();
        assertStatus(send(browser, "GET", "/users", null, access, false, null), 403);
    }

    @Test
    void activeCookieCannotCreateAnotherSessionAndUnknownFieldsCannotBind() throws Exception {
        fixture(false);
        Browser browser = new Browser();
        csrf(browser);
        var extraField = Map.of("username", USERNAME, "password", PASSWORD, "role", "ADMIN");
        assertStatus(send(browser, "POST", "/auth/login", extraField, null, true,
                AuthTestSupport.ORIGIN), 400);
        assertThat(count("auth_sessions")).isZero();
        login(browser, PASSWORD);
        csrf(browser);
        var conflict = send(browser, "POST", "/auth/login", credentials(PASSWORD), null, true,
                AuthTestSupport.ORIGIN);
        assertStatus(conflict, 409);
        assertThat(code(conflict)).isEqualTo("AUTH_SESSION_EXISTS");
        assertThat(count("auth_sessions")).isEqualTo(1);
    }

    @Test
    void logoutRevokesAccessAndRemainsUsableWithStaleBearerOrAbsentCookie() throws Exception {
        fixture(false);
        Browser browser = new Browser();
        String access = login(browser, PASSWORD);
        csrf(browser);
        // A stale/broken bearer must not prevent the cookie cleanup route.
        var logout = send(browser, "POST", "/auth/logout", null, "invalid.stale.token", true,
                AuthTestSupport.ORIGIN);
        assertStatus(logout, 200);
        assertThat(hasCookie(browser, REFRESH)).isFalse();
        assertThat(hasCookie(browser, CSRF_COOKIE)).isFalse();
        assertStatus(send(browser, "GET", "/auth/me", null, access, false, null), 401);
        assertThat(maintenance.queryForObject(
                "SELECT COUNT(*) FROM auth_sessions WHERE revoked_at IS NOT NULL", Integer.class)).isEqualTo(1);
        csrf(browser);
        assertStatus(send(browser, "POST", "/auth/logout", null, null, true,
                AuthTestSupport.ORIGIN), 200);
    }

    @Test
    void refreshStoresOnlyDigestsAndReplayRevokesItsNewDescendant() throws Exception {
        fixture(false);
        Browser browser = new Browser();
        login(browser, PASSWORD);
        String predecessor = cookie(browser, REFRESH);
        byte[] storedDigest = maintenance.queryForObject("SELECT token_hash FROM refresh_tokens", byte[].class);
        assertThat(Arrays.equals(storedDigest, MessageDigest.getInstance("SHA-256")
                .digest(predecessor.getBytes(StandardCharsets.US_ASCII)))).isTrue();
        Instant familyExpiry = maintenance.queryForObject("SELECT expires_at FROM auth_sessions",
                java.sql.Timestamp.class).toInstant();
        csrf(browser);
        var rotated = send(browser, "POST", "/auth/refresh", null, null, true, AuthTestSupport.ORIGIN);
        assertStatus(rotated, 200);
        String descendantAccess = access(rotated);
        assertThat(cookie(browser, REFRESH).equals(predecessor)).isFalse();
        assertThat(count("refresh_tokens")).isEqualTo(2);
        assertThat(maintenance.queryForObject(
                "SELECT COUNT(*) FROM refresh_tokens WHERE consumed_at IS NOT NULL AND replaced_by_id IS NOT NULL",
                Integer.class)).isEqualTo(1);
        assertThat(maintenance.queryForObject("SELECT expires_at FROM auth_sessions",
                java.sql.Timestamp.class).toInstant()).isEqualTo(familyExpiry);
        assertThat(cookieObject(browser, REFRESH).getMaxAge()).isBetween(1L, 604800L);

        // A password-change restriction must not hide known predecessor reuse.
        maintenance.update("UPDATE users SET must_change_password=TRUE WHERE username=?", USERNAME);
        var replay = sendFixedCookies("/auth/refresh", cookieHeader(browser, predecessor), browser.csrf);
        assertStatus(replay, 401);
        assertThat(code(replay)).isEqualTo("UNAUTHENTICATED");
        assertThat(maintenance.queryForObject(
                "SELECT COUNT(*) FROM auth_sessions WHERE revoked_at IS NOT NULL", Integer.class)).isEqualTo(1);
        assertStatus(send(browser, "GET", "/auth/me", null, descendantAccess, false, null), 401);
    }

    @Test
    void concurrentRefreshHasOneSuccessAndCommitsFamilyRevocationForTheReplay() throws Exception {
        fixture(false);
        Browser browser = new Browser();
        login(browser, PASSWORD);
        csrf(browser);
        String fixedCookieHeader = cookieHeader(browser, cookie(browser, REFRESH));
        HttpClient parallel = HttpClient.newHttpClient();
        HttpRequest first = fixedCookieRequest("/auth/refresh", fixedCookieHeader, browser.csrf);
        HttpRequest second = fixedCookieRequest("/auth/refresh", fixedCookieHeader, browser.csrf);
        var one = parallel.sendAsync(first, HttpResponse.BodyHandlers.ofString());
        var two = parallel.sendAsync(second, HttpResponse.BodyHandlers.ofString());
        CompletableFuture.allOf(one, two).get(30, TimeUnit.SECONDS);
        List<HttpResponse<String>> responses = List.of(one.join(), two.join());
        assertThat(responses.stream().map(HttpResponse::statusCode).sorted().toList())
                .containsExactly(200, 401);
        String newAccess = access(responses.stream().filter(r -> r.statusCode() == 200).findFirst().orElseThrow());
        assertThat(count("refresh_tokens")).isEqualTo(2);
        assertThat(maintenance.queryForObject(
                "SELECT COUNT(*) FROM auth_sessions WHERE revoked_at IS NOT NULL", Integer.class)).isEqualTo(1);
        assertStatus(send(browser, "GET", "/auth/me", null, newAccess, false, null), 401);
    }

    @Test
    void subSecondFamilyLifetimeDoesNotConsumeTheRefreshCredential() throws Exception {
        fixture(false);
        Browser browser = new Browser();
        login(browser, PASSWORD);
        csrf(browser);
        maintenance.update("UPDATE auth_sessions SET expires_at=UTC_TIMESTAMP(6)+INTERVAL 500000 MICROSECOND");
        maintenance.update("UPDATE refresh_tokens t JOIN auth_sessions s ON s.family_id=t.family_id "
                + "SET t.expires_at=s.expires_at");
        var expired = send(browser, "POST", "/auth/refresh", null, null, true, AuthTestSupport.ORIGIN);
        assertStatus(expired, 401);
        assertThat(count("refresh_tokens")).isEqualTo(1);
        assertThat(maintenance.queryForObject(
                "SELECT COUNT(*) FROM refresh_tokens WHERE consumed_at IS NOT NULL", Integer.class)).isZero();
    }

    @Test
    void fiveFailuresPersistTheLockAndLockedRequestsDoNotExtendIt() throws Exception {
        fixture(false);
        Browser browser = new Browser();
        csrf(browser);
        String genericMessage = null;
        for (int attempt = 1; attempt <= 5; attempt++) {
            var failed = send(browser, "POST", "/auth/login", credentials(WRONG_PASSWORD), null, true,
                    AuthTestSupport.ORIGIN);
            assertStatus(failed, 401);
            assertThat(code(failed)).isEqualTo("INVALID_CREDENTIALS");
            genericMessage = json.readTree(failed.body()).path("message").asText();
            assertThat(maintenance.queryForObject("SELECT failed_login_count FROM users WHERE username=?",
                    Integer.class, USERNAME)).isEqualTo(attempt);
        }
        Instant lockedUntil = maintenance.queryForObject("SELECT locked_until FROM users WHERE username=?",
                java.sql.Timestamp.class, USERNAME).toInstant();
        var locked = send(browser, "POST", "/auth/login", credentials(PASSWORD), null, true,
                AuthTestSupport.ORIGIN);
        assertStatus(locked, 401);
        assertThat(json.readTree(locked.body()).path("message").asText()).isEqualTo(genericMessage);
        assertThat(maintenance.queryForObject("SELECT locked_until FROM users WHERE username=?",
                java.sql.Timestamp.class, USERNAME).toInstant()).isEqualTo(lockedUntil);
        var unknown = send(browser, "POST", "/auth/login",
                Map.of("username", "absent_fixture", "password", WRONG_PASSWORD), null, true,
                AuthTestSupport.ORIGIN);
        assertStatus(unknown, 401);
        assertThat(json.readTree(unknown.body()).path("message").asText()).isEqualTo(genericMessage);
        assertThat(count("auth_sessions")).isZero();

        maintenance.update("UPDATE users SET failed_window_started_at=UTC_TIMESTAMP(6)-INTERVAL 16 MINUTE,"
                + "locked_until=UTC_TIMESTAMP(6)-INTERVAL 1 MINUTE WHERE username=?", USERNAME);
        login(browser, PASSWORD);
        assertThat(maintenance.queryForObject("SELECT failed_login_count FROM users WHERE username=?",
                Integer.class, USERNAME)).isZero();
        assertThat(maintenance.queryForObject("SELECT locked_until FROM users WHERE username=?",
                java.sql.Timestamp.class, USERNAME)).isNull();
        assertThat(maintenance.queryForObject(
                "SELECT COUNT(*) FROM audit_logs WHERE outcome='FAILURE'", Integer.class)).isGreaterThanOrEqualTo(5);
    }

    @Test
    void temporaryPasswordCannotRefreshAndChangingItRevokesAllCredentials() throws Exception {
        fixture(true);
        Browser browser = new Browser();
        String access = login(browser, PASSWORD);
        var me = send(browser, "GET", "/auth/me", null, access, false, null);
        assertStatus(me, 200);
        assertThat(json.readTree(me.body()).path("data").path("mustChangePassword").asBoolean()).isTrue();
        csrf(browser);
        var refresh = send(browser, "POST", "/auth/refresh", null, null, true, AuthTestSupport.ORIGIN);
        assertStatus(refresh, 403);
        assertThat(code(refresh)).isEqualTo("PASSWORD_CHANGE_REQUIRED");
        var changed = send(browser, "POST", "/auth/change-password",
                Map.of("currentPassword", PASSWORD, "newPassword", NEW_PASSWORD), access, false, null);
        assertStatus(changed, 200);
        assertThat(hasCookie(browser, REFRESH)).isFalse();
        assertThat(hasCookie(browser, CSRF_COOKIE)).isFalse();
        assertStatus(send(browser, "GET", "/auth/me", null, access, false, null), 401);
        assertThat(maintenance.queryForObject("SELECT must_change_password FROM users WHERE username=?",
                Boolean.class, USERNAME)).isFalse();
        assertThat(maintenance.queryForObject("SELECT security_version FROM users WHERE username=?",
                Long.class, USERNAME)).isEqualTo(1L);
        login(new Browser(), NEW_PASSWORD);
    }

    @Test
    void logoutAllAndCurrentDatabaseStateInvalidateOtherDeviceAccess() throws Exception {
        fixture(false);
        Browser first = new Browser();
        Browser second = new Browser();
        String firstAccess = login(first, PASSWORD);
        String secondAccess = login(second, PASSWORD);
        assertThat(count("auth_sessions")).isEqualTo(2);
        assertStatus(send(first, "POST", "/auth/logout-all", null, firstAccess, false, null), 200);
        assertStatus(send(second, "GET", "/auth/me", null, secondAccess, false, null), 401);
        assertThat(maintenance.queryForObject(
                "SELECT COUNT(*) FROM auth_sessions WHERE revoked_at IS NOT NULL", Integer.class)).isEqualTo(2);
        Browser third = new Browser();
        String thirdAccess = login(third, PASSWORD);
        maintenance.update("UPDATE users SET active=FALSE WHERE username=?", USERNAME);
        assertStatus(send(third, "GET", "/auth/me", null, thirdAccess, false, null), 401);
        maintenance.update("UPDATE users SET active=TRUE WHERE username=?", USERNAME);
        maintenance.update("UPDATE auth_sessions SET expires_at=created_at+INTERVAL 1 MICROSECOND "
                + "WHERE revoked_at IS NULL");
        // The JWT is still cryptographically valid; the database deadline wins.
        assertStatus(send(third, "GET", "/auth/me", null, thirdAccess, false, null), 401);
    }

    @Test
    void concurrentFirstAdminProvisioningCreatesExactlyOneAdministrator() throws Exception {
        var start = new CountDownLatch(1);
        var ready = new CountDownLatch(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var results = new ArrayList<java.util.concurrent.Future<Integer>>();
            for (String username : List.of("bootstrap_one", "bootstrap_two")) {
                results.add(executor.submit(() -> {
                    ready.countDown();
                    if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Fixture start timeout");
                    try {
                        bootstrap.provision(username, PASSWORD, "Fixture administrator", "FIXTURE",
                                "Fixture shop", "Integration test address");
                        return 0;
                    }
                    catch (AuthFailure failure) {
                        if (failure.status() == 409 && "ADMIN_ALREADY_EXISTS".equals(failure.code())) return 1;
                        throw failure;
                    }
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<Integer> outcomes = new ArrayList<>();
            for (var result : results) outcomes.add(result.get(30, TimeUnit.SECONDS));
            assertThat(outcomes.stream().sorted().toList()).containsExactly(0, 1);
        }
        assertThat(count("users")).isEqualTo(1);
        assertThat(count("shops")).isEqualTo(1);
        assertThat(maintenance.queryForObject("SELECT COUNT(*) FROM user_roles ur "
                + "JOIN roles r ON r.id=ur.role_id WHERE r.code='ADMIN'", Integer.class)).isEqualTo(1);
    }

    private void fixture(boolean mustChange) {
        maintenance.update("INSERT INTO shops(code,name,address) VALUES ('FIXTURE','Fixture shop','Test address')");
        maintenance.update("INSERT INTO users(username,password_hash,display_name,must_change_password) VALUES (?,?,?,?)",
                USERNAME, passwords.encode(PASSWORD), "Auth fixture", mustChange);
        maintenance.update("INSERT INTO user_roles(user_id,role_id) SELECT u.id,r.id FROM users u,roles r "
                + "WHERE u.username=? AND r.code='ADMIN'", USERNAME);
    }

    private int count(String table) {
        // The table name is a test-source constant, never request input.
        return maintenance.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    private Map<String, String> credentials(String password) {
        return Map.of("username", USERNAME, "password", password);
    }

    private String login(Browser browser, String password) throws Exception {
        if (browser.csrf == null || !hasCookie(browser, CSRF_COOKIE)) csrf(browser);
        var response = send(browser, "POST", "/auth/login", credentials(password), null, true,
                AuthTestSupport.ORIGIN);
        assertStatus(response, 200);
        browser.csrf = null;
        return access(response);
    }

    private void csrf(Browser browser) throws Exception {
        var response = send(browser, "GET", "/auth/csrf", null, null, false, AuthTestSupport.ORIGIN);
        assertStatus(response, 200);
        if (response.headers().allValues("Set-Cookie").stream()
                .anyMatch(value -> value.startsWith(CSRF_COOKIE + "="))) {
            assertCookie(response, CSRF_COOKIE, false);
        }
        assertThat(hasCookie(browser, CSRF_COOKIE)).isTrue();
        JsonNode data = json.readTree(response.body()).path("data");
        assertThat(data.path("headerName").asText()).isEqualTo("X-CSRF-Token");
        browser.csrf = data.path("token").asText();
        assertThat(browser.csrf.isBlank()).isFalse();
        assertThat(response.headers().firstValue("Cache-Control").orElse("").contains("no-store")).isTrue();
    }

    private String access(HttpResponse<String> response) throws Exception {
        JsonNode data = json.readTree(response.body()).path("data");
        assertThat(data.path("tokenType").asText()).isEqualTo("Bearer");
        assertThat(data.path("expiresIn").asInt()).isBetween(1, 900);
        String token = data.path("accessToken").asText();
        assertThat(token.isBlank()).isFalse();
        return token;
    }

    private String code(HttpResponse<String> response) throws Exception {
        return json.readTree(response.body()).path("code").asText();
    }

    private HttpResponse<String> send(Browser browser, String method, String path, Object body,
            String bearer, boolean includeCsrf, String origin) throws Exception {
        var builder = HttpRequest.newBuilder(uri(path)).timeout(Duration.ofSeconds(20));
        if (origin != null) builder.header("Origin", origin);
        if (bearer != null) builder.header("Authorization", "Bearer " + bearer);
        if (includeCsrf && browser.csrf != null) builder.header("X-CSRF-Token", browser.csrf);
        if (body != null) builder.header("Content-Type", "application/json");
        builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        return browser.client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> sendFixedCookies(String path, String cookieHeader, String csrf) throws Exception {
        return HttpClient.newHttpClient().send(fixedCookieRequest(path, cookieHeader, csrf),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest fixedCookieRequest(String path, String cookieHeader, String csrf) {
        return HttpRequest.newBuilder(uri(path)).timeout(Duration.ofSeconds(20))
                .header("Origin", AuthTestSupport.ORIGIN).header("Cookie", cookieHeader)
                .header("X-CSRF-Token", csrf).POST(HttpRequest.BodyPublishers.noBody()).build();
    }

    private URI uri(String path) {
        return URI.create("http://127.0.0.1:" + port + "/api/v1" + path);
    }

    private String cookieHeader(Browser browser, String refreshValue) {
        return browser.cookies.getCookieStore().getCookies().stream()
                .filter(cookie -> !cookie.hasExpired() && !REFRESH.equals(cookie.getName()))
                .map(cookie -> cookie.getName() + "=" + cookie.getValue())
                .collect(Collectors.joining("; ")) + "; " + REFRESH + "=" + refreshValue;
    }

    private boolean hasCookie(Browser browser, String name) {
        return browser.cookies.getCookieStore().getCookies().stream()
                .anyMatch(cookie -> name.equals(cookie.getName()) && !cookie.hasExpired());
    }

    private String cookie(Browser browser, String name) {
        return cookieObject(browser, name).getValue();
    }

    private HttpCookie cookieObject(Browser browser, String name) {
        return browser.cookies.getCookieStore().getCookies().stream()
                .filter(cookie -> name.equals(cookie.getName()) && !cookie.hasExpired())
                .findFirst().orElseThrow(() -> new IllegalStateException("Missing expected test cookie: " + name));
    }

    private void assertCookie(HttpResponse<String> response, String name, boolean persistent) {
        String header = response.headers().allValues("Set-Cookie").stream()
                .filter(value -> value.startsWith(name + "=")).findFirst().orElseThrow(
                        () -> new IllegalStateException("Missing expected Set-Cookie header: " + name));
        List<String> attributes = Arrays.stream(header.split(";")).skip(1)
                .map(value -> value.strip().toLowerCase(Locale.ROOT)).toList();
        // Assert booleans instead of printing a credential-bearing header on failure.
        assertThat(attributes.contains("httponly")).isTrue();
        assertThat(attributes.contains("samesite=strict")).isTrue();
        assertThat(attributes.contains("path=/api/v1/auth")).isTrue();
        assertThat(attributes.stream().anyMatch(value -> value.startsWith("domain="))).isFalse();
        assertThat(attributes.contains("secure")).isFalse(); // explicit loopback-only local profile
        assertThat(attributes.stream().anyMatch(value -> value.startsWith("max-age="))).isEqualTo(persistent);
    }

    private void assertStatus(HttpResponse<String> response, int expected) {
        // Never attach the complete HTTP body/cookies/tokens to assertion messages.
        assertThat(response.statusCode()).isEqualTo(expected);
    }

    private static final class Browser {
        final CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ORIGINAL_SERVER);
        final HttpClient client = HttpClient.newBuilder().cookieHandler(cookies).build();
        String csrf;
    }
}
