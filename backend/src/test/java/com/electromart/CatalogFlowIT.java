package com.electromart;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import com.electromart.auth.AuthFailure;
import com.electromart.auth.AuthOperations;
import com.electromart.auth.AuthPrincipal;
import com.electromart.auth.PasswordService;
import com.electromart.catalog.CatalogModels;
import com.electromart.catalog.CatalogService;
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
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Real HTTP + MySQL: permissions, reference invariants, concurrency and transactional audit. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("local")
class CatalogFlowIT {
    private static final String PASSWORD = "Catalog!Fixture!7Rt6#";
    @Autowired Flyway flyway;
    @Autowired JdbcTemplate runtime;
    @Autowired ObjectMapper json;
    @Autowired PasswordService passwords;
    @Autowired AuthOperations auth;
    @Autowired CatalogService catalog;
    @Autowired Clock clock;
    @Autowired PlatformTransactionManager transactions;
    @Value("${local.server.port}") int port;
    private JdbcTemplate maintenance;

    @DynamicPropertySource static void configure(DynamicPropertyRegistry registry) { AuthTestSupport.configure(registry); }

    @BeforeEach void prepare() {
        maintenance = new JdbcTemplate(flyway.getConfiguration().getDataSource());
        cleanup();
        new BootstrapService(flyway, passwords, clock).provision("catalog_admin", PASSWORD,
                "Catalogue fixture administrator", "CATALOG", "Catalogue fixture shop", "Disposable integration fixture");
    }
    @AfterEach void clean() { cleanup(); }

    private void cleanup() {
        if (maintenance == null) return;
        maintenance.execute("DROP TRIGGER IF EXISTS catalog_audit_rejection");
        maintenance.update("DELETE FROM product_prices");
        maintenance.update("DELETE FROM product_barcodes");
        maintenance.update("DELETE FROM product_units");
        maintenance.update("DELETE FROM products");
        maintenance.update("DELETE FROM categories");
        maintenance.update("DELETE FROM brands");
        maintenance.update("DELETE FROM tax_rates");
        maintenance.update("DELETE FROM units WHERE code NOT IN ('PCS','MTR','BOX')");
        maintenance.update("UPDATE units SET created_by=NULL,updated_by=NULL,active=TRUE,version=0 WHERE code IN ('PCS','MTR','BOX')");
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

    @Test void adminCreatesMetadataWithLosslessIdsBaseUnitAndAtomicAudit() throws Exception {
        Login admin = login("catalog_admin");
        References refs = references(admin.access());
        var response = request("POST", "/products", productInput(refs, " wire/a-1 ", "Cable"), admin.access(), null);
        assertStatus(response, 200);
        JsonNode product = data(response);
        assertThat(product.path("id").isString()).isTrue();
        assertThat(product.path("version").asString()).isEqualTo("0");
        assertThat(product.path("sku").asString()).isEqualTo("WIRE/A-1");
        assertThat(product.path("taxRate").asString()).isEqualTo("12.3456");
        assertThat(product.path("categoryId").isString()).isTrue();
        assertThat(product.path("categoryName").asString()).isEqualTo("Cables");
        assertThat(product.path("brandName").asString()).isEqualTo("Fixture brand");
        assertThat(response.headers().firstValue("ETag")).contains("\"0\"");
        assertThat(product.propertyNames()).doesNotContain("cost", "purchaseCost", "averageCost", "total", "status", "createdBy");
        assertThat(maintenance.queryForObject("SELECT COUNT(*) FROM product_units WHERE product_id=? AND unit_id=? AND factor=1.000000",
                Integer.class, product.path("id").asString(), refs.unit())).isEqualTo(1);
        JsonNode details = json.readTree(maintenance.queryForObject("SELECT details FROM audit_logs WHERE action='CATALOG_CREATE' AND entity_type='PRODUCTS'",
                String.class));
        assertThat(details.path("after").path("id").asString()).isEqualTo(product.path("id").asString());
        assertThat(details.path("before").isNull()).isTrue();
        assertThat(maintenance.queryForObject("SELECT created_by FROM products WHERE id=?", Long.class,
                product.path("id").asString())).isEqualTo(admin.principal().userId());
        assertStatus(request("GET", "/products/" + product.path("id").asString(), null, admin.access(), null), 200);
        assertStatus(request("POST", "/products/" + product.path("id").asString() + "/units", Map.of(), admin.access(), null), 403);
        assertStatus(request("PUT", "/products/" + product.path("id").asString() + "/stock", Map.of(), admin.access(), null), 403);
    }

    @Test void managerCanMaintainAndCashierSeesOnlySafeActiveMetadata() throws Exception {
        Login admin = login("catalog_admin");
        Login manager = staff("catalog_manager", "MANAGER");
        Login cashier = staff("catalog_cashier", "CASHIER");
        assertStatus(request("POST", "/categories", Map.of("name", "Manager category"), manager.access(), null), 200);
        References refs = references(admin.access());
        String active = id(request("POST", "/products", productInput(refs, "ACTIVE", "Active product"), admin.access(), null));
        String inactive = id(request("POST", "/products", productInput(refs, "INACTIVE", "Inactive product"), admin.access(), null));
        assertStatus(request("POST", "/products/" + inactive + "/deactivate", Map.of(), admin.access(), "\"0\""), 200);
        assertStatus(request("GET", "/products", null, null, null), 401);
        var list = request("GET", "/products?size=100", null, cashier.access(), null);
        assertStatus(list, 200);
        assertThat(data(list).path("totalElements").asLong()).isEqualTo(1);
        assertThat(data(list).path("items").get(0).path("id").asString()).isEqualTo(active);
        assertStatus(request("GET", "/products/" + inactive, null, cashier.access(), null), 404);
        assertStatus(request("GET", "/products?active=false", null, cashier.access(), null), 403);
        for (String path : List.of("/categories", "/brands", "/units", "/tax-rates", "/products")) {
            assertStatus(request("POST", path, Map.of(), cashier.access(), null), 403);
        }
        assertThat(data(request("GET", "/products", null, manager.access(), null)).path("totalElements").asLong()).isEqualTo(2);
        maintenance.update("UPDATE users SET must_change_password=TRUE WHERE id=?", manager.principal().userId());
        assertStatus(request("GET", "/products", null, manager.access(), null), 403);
    }

    @Test void masterReadsAreVersionedAndCashierCannotDiscoverInactiveIds() throws Exception {
        Login admin = login("catalog_admin");
        Login cashier = staff("catalog_cashier", "CASHIER");
        Map<String, Map<String, Object>> inputs = new LinkedHashMap<>();
        inputs.put("categories", Map.of("name", "Standalone category"));
        inputs.put("brands", Map.of("name", "Standalone brand"));
        inputs.put("units", Map.of("code", "TEST_UNIT", "name", "Test unit", "fractional", false));
        inputs.put("tax-rates", taxInput("TEST_TAX", "0", "2026-01-01"));
        for (var entry : inputs.entrySet()) {
            String path = "/" + entry.getKey();
            String id = id(request("POST", path, entry.getValue(), admin.access(), null));
            assertStatus(request("GET", path + "/" + id, null, cashier.access(), null), 200);
            var update = request("PUT", path + "/" + id, entry.getValue(), admin.access(), "\"0\"");
            assertStatus(update, 200); assertThat(update.headers().firstValue("ETag")).contains("\"1\"");
            assertStatus(request("POST", path + "/" + id + "/deactivate", null, admin.access(), "\"1\""), 200);
            assertStatus(request("GET", path + "/" + id, null, cashier.access(), null), 404);
            assertStatus(request("GET", path + "?active=false", null, cashier.access(), null), 403);
            assertStatus(request("GET", path + "/" + id, null, admin.access(), null), 200);
            assertStatus(request("PUT", path + "/" + id, entry.getValue(), admin.access(), "\"2\""), 409);
        }
    }

    @Test void versionAndUniqueConstraintsPreventStaleOrDuplicateWrites() throws Exception {
        Login admin = login("catalog_admin");
        References refs = references(admin.access());
        String id = id(request("POST", "/products", productInput(refs, "UNIQUE", "Original"), admin.access(), null));
        String path = "/products/" + id;
        assertCode(request("PUT", path, productInput(refs, "UNIQUE", "Missing header"), admin.access(), null), 428, "PRECONDITION_REQUIRED");
        assertCode(request("PUT", path, productInput(refs, "UNIQUE", "Weak header"), admin.access(), "W/\"0\""), 400, "INVALID_REQUEST");
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> { start.await(); return request("PUT", path,
                    productInput(refs, "UNIQUE", "First"), admin.access(), "\"0\""); });
            var second = pool.submit(() -> { start.await(); return request("PUT", path,
                    productInput(refs, "UNIQUE", "Second"), admin.access(), "\"0\""); });
            start.countDown();
            assertThat(List.of(first.get(10, TimeUnit.SECONDS).statusCode(), second.get(10, TimeUnit.SECONDS).statusCode()))
                    .containsExactlyInAnyOrder(200, 409);
        }
        assertThat(data(request("GET", path, null, admin.access(), null)).path("version").asString()).isEqualTo("1");
        assertThat(maintenance.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE action='CATALOG_UPDATE' AND entity_type='PRODUCTS'", Integer.class)).isEqualTo(1);
        assertCode(request("POST", "/products", productInput(refs, "unique", "Duplicate"), admin.access(), null), 409, "DUPLICATE_SKU");
        assertCode(request("POST", "/categories", Map.of("name", "cables"), admin.access(), null), 409, "DUPLICATE_NAME");
        assertCode(request("POST", "/units", Map.of("code", "pcs", "name", "Duplicate pieces", "fractional", false), admin.access(), null), 409, "DUPLICATE_CODE");
        assertCode(request("POST", "/tax-rates", taxInput("CATALOG_TEST", "12.3456", "2026-01-01"), admin.access(), null), 409, "DUPLICATE_CODE");
    }

    @Test void referenceAndUnitRulesPreserveExistingProductMeaning() throws Exception {
        Login admin = login("catalog_admin"); References refs = references(admin.access());
        String id = id(request("POST", "/products", productInput(refs, "REF", "Referenced"), admin.access(), null));
        for (String path : List.of("/categories/" + refs.category(), "/brands/" + refs.brand(), "/units/" + refs.unit(), "/tax-rates/" + refs.tax())) {
            assertCode(request("POST", path + "/deactivate", Map.of(), admin.access(), "\"0\""), 409, "REFERENCED_RECORD");
        }
        String otherUnit = id(request("POST", "/units", Map.of("code", "OTHER", "name", "Other", "fractional", false), admin.access(), null));
        var changedBase = productInput(refs, "REF", "Changed base"); changedBase.put("baseUnitId", otherUnit);
        assertCode(request("PUT", "/products/" + id, changedBase, admin.access(), "\"0\""), 409, "BASE_UNIT_IMMUTABLE");
        assertCode(request("PUT", "/units/" + refs.unit(), Map.of("code", "CAT_UNIT", "name", "Unit", "fractional", true), admin.access(), "\"0\""), 409, "REFERENCED_RECORD");
        assertStatus(request("PUT", "/units/" + refs.unit(), Map.of("code", "CAT_UNIT", "name", "Renamed unit", "fractional", false), admin.access(), "\"0\""), 200);
        assertCode(request("PUT", "/tax-rates/" + refs.tax(), taxInput("CATALOG_TEST", "1", "2026-01-01"), admin.access(), "\"0\""), 409, "REFERENCED_RECORD");
        assertStatus(request("POST", "/products/" + id + "/deactivate", Map.of(), admin.access(), "\"0\""), 200);
        long auditBefore = catalogueAudits();
        assertStatus(request("POST", "/products/" + id + "/deactivate", Map.of(), admin.access(), "\"1\""), 200);
        assertThat(catalogueAudits()).isEqualTo(auditBefore);
        assertStatus(request("POST", "/categories/" + refs.category() + "/deactivate", Map.of(), admin.access(), "\"0\""), 200);
        assertCode(request("POST", "/products", productInput(refs, "NEW", "Bad reference"), admin.access(), null), 400, "INVALID_REFERENCE");
        assertThat(maintenance.queryForObject("SELECT COUNT(*) FROM product_units WHERE product_id=? AND factor=1", Integer.class, id)).isEqualTo(1);
    }

    @Test void searchIsLiteralAndInputTypesBoundsAndServerFieldsAreRejected() throws Exception {
        Login admin = login("catalog_admin");
        request("POST", "/categories", Map.of("name", "100% real"), admin.access(), null);
        request("POST", "/categories", Map.of("name", "100 percent"), admin.access(), null);
        var search = request("GET", "/categories?search=%25&sort=name,asc", null, admin.access(), null);
        assertStatus(search, 200); assertThat(data(search).path("totalElements").asLong()).isEqualTo(1);
        assertThat(data(search).path("items").get(0).path("name").asString()).isEqualTo("100% real");
        for (String query : List.of("size=101", "page=10001", "active=1", "shopId=1", "sort=cost,asc", "page=0&page=1")) {
            assertStatus(request("GET", "/products?" + query, null, admin.access(), null), 400);
        }
        References refs = references(admin.access());
        var body = productInput(refs, "BAD", "Not saved"); body.put("categoryId", Long.parseLong(refs.category()));
        assertStatus(request("POST", "/products", body, admin.access(), null), 400);
        body = productInput(refs, "BAD", "Not saved"); body.put("createdBy", admin.principal().userId());
        assertStatus(request("POST", "/products", body, admin.access(), null), 400);
        body = productInput(refs, "BAD", "Not saved"); body.put("openingStock", "10");
        assertStatus(request("POST", "/products", body, admin.access(), null), 400);
        assertThat(maintenance.queryForObject("SELECT COUNT(*) FROM products", Integer.class)).isZero();
    }

    @Test void auditFailureRollsBackTheProductAndItsBaseConversion() throws Exception {
        Login admin = login("catalog_admin"); References refs = references(admin.access());
        long before = catalogueAudits();
        maintenance.execute("CREATE TRIGGER catalog_audit_rejection BEFORE INSERT ON audit_logs FOR EACH ROW "
                + "BEGIN IF NEW.action='CATALOG_CREATE' AND NEW.entity_type='PRODUCTS' THEN "
                + "SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Disposable audit rejection'; END IF; END");
        try {
            var result = request("POST", "/products", productInput(refs, "ROLLBACK", "Should roll back"), admin.access(), null);
            assertCode(result, 503, "CATALOG_STORE_UNAVAILABLE");
            assertThat(result.body()).doesNotContain("Disposable audit rejection", "INSERT INTO", "jdbc:");
            assertThat(maintenance.queryForObject("SELECT COUNT(*) FROM products", Integer.class)).isZero();
            assertThat(maintenance.queryForObject("SELECT COUNT(*) FROM product_units", Integer.class)).isZero();
            assertThat(catalogueAudits()).isEqualTo(before);
        } finally { maintenance.execute("DROP TRIGGER IF EXISTS catalog_audit_rejection"); }
    }

    @Test void revocationWaitsForAuthorizedWriteAndLaterWritesRecheckCurrentState() throws Exception {
        Login admin = login("catalog_admin");
        CountDownLatch authorized = new CountDownLatch(1), release = new CountDownLatch(1), revokeStarted = new CountDownLatch(1);
        AuthOperations paused = mock(AuthOperations.class);
        when(paused.authenticate(anyLong(), anyString(), anyLong(), anyLong())).thenAnswer(invocation -> {
            AuthPrincipal live = auth.authenticate(invocation.getArgument(0), invocation.getArgument(1),
                    invocation.getArgument(2), invocation.getArgument(3));
            authorized.countDown();
            if (!release.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Fixture barrier timed out");
            return live;
        });
        CatalogService held = new CatalogService(runtime, paused, json, clock, transactions);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var write = pool.submit(() -> held.createName(admin.principal(), CatalogModels.Kind.CATEGORY,
                    new CatalogModels.NameInput("Committed before revoke"), "catalog-fixture"));
            assertThat(authorized.await(5, TimeUnit.SECONDS)).isTrue();
            var revoke = pool.submit(() -> { revokeStarted.countDown(); auth.logoutAll(admin.principal(), "catalog-revoke"); });
            assertThat(revokeStarted.await(5, TimeUnit.SECONDS)).isTrue();
            try { assertThatThrownBy(() -> revoke.get(150, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class); }
            finally { release.countDown(); }
            assertThat(write.get(5, TimeUnit.SECONDS).id()).isNotBlank();
            revoke.get(5, TimeUnit.SECONDS);
        } finally { release.countDown(); }
        assertThatThrownBy(() -> catalog.createName(admin.principal(), CatalogModels.Kind.CATEGORY,
                new CatalogModels.NameInput("Must not commit"), "catalog-fixture"))
                .isInstanceOfSatisfying(AuthFailure.class, failure -> assertThat(failure.status()).isEqualTo(401));
        assertThat(maintenance.queryForObject("SELECT COUNT(*) FROM categories", Integer.class)).isEqualTo(1);
        assertStatus(request("GET", "/categories", null, admin.access(), null), 401);
    }

    @Test void idsLargerThanJavascriptSafeIntegerRemainExactAcrossReadAndUpdate() throws Exception {
        Login admin = login("catalog_admin");
        long id = 9_007_199_254_740_993L;
        maintenance.update("INSERT INTO categories (id,name,active,version) VALUES (?,?,TRUE,?)", id, "Large ID fixture", id);
        var result = request("GET", "/categories/" + id, null, admin.access(), null);
        assertStatus(result, 200);
        assertThat(data(result).path("id").asString()).isEqualTo(Long.toString(id));
        assertThat(data(result).path("version").asString()).isEqualTo(Long.toString(id));
        assertThat(result.headers().firstValue("ETag")).contains("\"" + id + "\"");
        var changed = request("PUT", "/categories/" + id, Map.of("name", "Large ID updated"), admin.access(), "\"" + id + "\"");
        assertStatus(changed, 200);
        assertThat(data(changed).path("version").asString()).isEqualTo(Long.toString(id + 1));
    }

    @Test void sessionExpiryWhileWaitingForTheWriteFenceCannotCreateData() throws Exception {
        Login admin = login("catalog_admin");
        AtomicReference<Instant> current = new AtomicReference<>(clock.instant());
        Clock controlled = new Clock() {
            @Override public ZoneId getZone() { return clock.getZone(); }
            @Override public Clock withZone(ZoneId zone) { return Clock.fixed(current.get(), zone); }
            @Override public Instant instant() { return current.get(); }
        };
        CountDownLatch authorized = new CountDownLatch(1);
        AuthOperations observed = mock(AuthOperations.class);
        when(observed.authenticate(anyLong(), anyString(), anyLong(), anyLong())).thenAnswer(invocation -> {
            AuthPrincipal live = auth.authenticate(invocation.getArgument(0), invocation.getArgument(1),
                    invocation.getArgument(2), invocation.getArgument(3));
            authorized.countDown();
            return live;
        });
        CatalogService timed = new CatalogService(runtime, observed, json, controlled, transactions);
        long auditBefore = catalogueAudits();
        try (var connection = flyway.getConfiguration().getDataSource().getConnection();
             var pool = Executors.newSingleThreadExecutor()) {
            connection.setAutoCommit(false);
            try {
                try (var statement = connection.createStatement();
                     var result = statement.executeQuery("SELECT id FROM catalog_write_lock WHERE id=1 FOR UPDATE")) {
                    assertThat(result.next()).isTrue();
                }
                var write = pool.submit(() -> timed.createName(admin.principal(), CatalogModels.Kind.CATEGORY,
                        new CatalogModels.NameInput("Expired while queued"), "catalog-expiry"));
                assertThat(authorized.await(5, TimeUnit.SECONDS)).isTrue();
                current.set(admin.principal().sessionExpiresAt());
                connection.commit();
                assertThatThrownBy(() -> write.get(5, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(AuthFailure.class)
                        .satisfies(failure -> assertThat(((AuthFailure) failure.getCause()).status()).isEqualTo(401));
            } finally { connection.rollback(); }
        }
        assertThat(maintenance.queryForObject("SELECT COUNT(*) FROM categories", Integer.class)).isZero();
        assertThat(catalogueAudits()).isEqualTo(auditBefore);
    }

    private References references(String token) throws Exception {
        String category = id(request("POST", "/categories", Map.of("name", "Cables"), token, null));
        String brand = id(request("POST", "/brands", Map.of("name", "Fixture brand"), token, null));
        String unit = id(request("POST", "/units", Map.of("code", "CAT_UNIT", "name", "Fixture unit", "fractional", false), token, null));
        String tax = id(request("POST", "/tax-rates", taxInput("CATALOG_TEST", "12.3456", "2026-01-01"), token, null));
        return new References(category, brand, unit, tax);
    }
    private Map<String, Object> productInput(References refs, String sku, String name) {
        Map<String, Object> input = new LinkedHashMap<>();
        input.put("sku", sku); input.put("name", name); input.put("categoryId", refs.category());
        input.put("brandId", refs.brand()); input.put("baseUnitId", refs.unit()); input.put("taxRateId", refs.tax());
        input.put("hsn", ""); input.put("warrantyMonths", 12);
        return input;
    }
    private static Map<String, Object> taxInput(String code, String rate, String from) {
        return Map.of("code", code, "rate", rate, "effectiveFrom", from);
    }
    private Login staff(String username, String role) throws Exception {
        maintenance.update("INSERT INTO users (username,password_hash,display_name) VALUES (?,?,?)", username, passwords.encode(PASSWORD), "Catalogue fixture " + role);
        maintenance.update("INSERT INTO user_roles (user_id,role_id) SELECT u.id,r.id FROM users u CROSS JOIN roles r WHERE u.username=? AND r.code=?", username, role);
        return login(username);
    }
    private Login login(String username) throws Exception {
        HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL))
                .connectTimeout(Duration.ofSeconds(5)).build();
        var csrf = client.send(HttpRequest.newBuilder(uri("/auth/csrf")).GET().build(), HttpResponse.BodyHandlers.ofString());
        String csrfToken = data(csrf).path("token").asString();
        var response = client.send(HttpRequest.newBuilder(uri("/auth/login"))
                .header("Origin", AuthTestSupport.ORIGIN).header("X-CSRF-Token", csrfToken)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of("username", username, "password", PASSWORD))))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertStatus(response, 200);
        long user = maintenance.queryForObject("SELECT id FROM users WHERE username=?", Long.class, username);
        String family = maintenance.queryForObject("SELECT family_id FROM auth_sessions WHERE user_id=? AND revoked_at IS NULL ORDER BY id DESC LIMIT 1", String.class, user);
        long shop = maintenance.queryForObject("SELECT id FROM shops", Long.class);
        return new Login(data(response).path("accessToken").asString(), auth.authenticate(user, family, shop, 0));
    }
    private HttpResponse<String> request(String method, String path, Object body, String token, String match) throws Exception {
        var builder = HttpRequest.newBuilder(uri(path)).timeout(Duration.ofSeconds(10));
        if (token != null) builder.header("Authorization", "Bearer " + token);
        if (match != null) builder.header("If-Match", match);
        if (body != null) builder.header("Content-Type", "application/json");
        builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        return HttpClient.newHttpClient().send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }
    private URI uri(String path) { return URI.create("http://127.0.0.1:" + port + "/api/v1" + path); }
    private JsonNode data(HttpResponse<String> response) { return json.readTree(response.body()).path("data"); }
    private String id(HttpResponse<String> response) { assertStatus(response, 200); return data(response).path("id").asString(); }
    private void assertStatus(HttpResponse<String> response, int status) {
        // Do not print response bodies; they may contain auth tokens on a failed fixture setup.
        assertThat(response.statusCode()).as("HTTP status").isEqualTo(status);
    }
    private void assertCode(HttpResponse<String> response, int status, String code) {
        assertStatus(response, status); assertThat(json.readTree(response.body()).path("code").asString()).isEqualTo(code);
    }
    private long catalogueAudits() { return maintenance.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE action LIKE 'CATALOG_%'", Long.class); }
    private record References(String category, String brand, String unit, String tax) { }
    private record Login(String access, AuthPrincipal principal) {
        @Override public String toString() { return "CatalogLogin[redacted]"; }
    }
}
