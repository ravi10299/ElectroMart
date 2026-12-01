package com.electromart;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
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
import com.electromart.catalog.trade.TradeModels;
import com.electromart.catalog.trade.TradeService;
import com.electromart.catalog.trade.TradeValidation;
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

/** Real HTTP and MySQL proofs for money precision, role scope, immutable history and transaction races. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("local")
class TradeFlowIT {
    private static final String PASSWORD = "Trade!Fixture!9Gr4#";
    @Autowired Flyway flyway;
    @Autowired JdbcTemplate runtime;
    @Autowired ObjectMapper json;
    @Autowired PasswordService passwords;
    @Autowired AuthOperations auth;
    @Autowired TradeService trade;
    @Autowired Clock clock;
    @Autowired PlatformTransactionManager transactions;
    @Value("${local.server.port}") int port;
    private JdbcTemplate maintenance;

    @DynamicPropertySource static void configure(DynamicPropertyRegistry registry) { AuthTestSupport.configure(registry); }
    @BeforeEach void prepare() {
        maintenance = new JdbcTemplate(flyway.getConfiguration().getDataSource());
        cleanup();
        new BootstrapService(flyway, passwords, clock).provision("trade_admin", PASSWORD,
                "Selling fixture administrator", "TRADE", "Selling fixture shop", "Disposable integration fixture");
    }
    @AfterEach void clean() { cleanup(); }
    private void cleanup() {
        if (maintenance == null) return;
        maintenance.execute("DROP TRIGGER IF EXISTS trade_audit_rejection");
        maintenance.update("DELETE FROM product_barcodes");
        maintenance.update("DELETE FROM product_prices");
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

    @Test void pricesAreExactOptionalAndAppendOnlyWithAtomicVersionedHistory() throws Exception {
        Login admin = login("trade_admin"); String product = product(admin.access(), "PRICE");
        var empty = request("GET", path(product, "/selling-details"), null, admin.access(), null);
        assertStatus(empty, 200); assertThat(data(empty).path("currentPrice").isNull()).isTrue();
        assertThat(data(empty).path("currency").asString()).isEqualTo("INR");
        assertThat(empty.headers().firstValue("ETag")).contains("\"0\"");
        var first = request("PUT", path(product, "/prices"), price("999999999999999.9999", "0", "Initial tiers"), admin.access(), "\"0\"");
        assertStatus(first, 200);
        assertThat(data(first).path("version").asString()).isEqualTo("1");
        assertThat(data(first).path("product").path("version").asString()).isEqualTo("1");
        assertThat(data(first).path("currentPrice").path("retailPrice").asString()).isEqualTo("999999999999999.9999");
        assertThat(data(first).path("currentPrice").path("wholesalePrice").asString()).isEqualTo("0.0000");
        assertThat(data(first).path("currentPrice").propertyNames()).containsExactlyInAnyOrder("id", "productVersion", "retailPrice", "wholesalePrice", "taxBasis", "changedAt");
        assertStatus(request("PUT", path(product, "/prices"), price("12.3", null, "Wholesale disabled"), admin.access(), "\"1\""), 200);
        var repeated = request("PUT", path(product, "/prices"), price("12.3", null, "Reviewed unchanged amount"), admin.access(), "\"2\"");
        assertStatus(repeated, 200); assertThat(data(repeated).path("version").asString()).isEqualTo("3");
        assertThat(data(repeated).path("currentPrice").path("wholesalePrice").isNull()).isTrue();
        var history = request("GET", path(product, "/prices/history?size=2"), null, admin.access(), null);
        assertStatus(history, 200); assertThat(data(history).path("totalElements").asLong()).isEqualTo(3);
        assertThat(data(history).path("items").size()).isEqualTo(2);
        assertThat(data(history).path("items").get(0).path("reason").asString()).isEqualTo("Reviewed unchanged amount");
        assertThat(data(history).path("items").get(0).path("changedBy").asString()).isEqualTo(Long.toString(admin.principal().userId()));
        var oldest = request("GET", path(product, "/prices/history?page=1&size=2"), null, admin.access(), null);
        assertThat(data(oldest).path("items").get(0).path("retailPrice").asString()).isEqualTo("999999999999999.9999");
        assertCode(request("PUT", path(product, "/prices"), price("5", null, "Stale form"), admin.access(), "\"2\""), 409, "VERSION_CONFLICT");
        assertThat(count("product_prices")).isEqualTo(3); assertThat(audits()).isEqualTo(3);
        String audit = maintenance.queryForObject("SELECT details FROM audit_logs WHERE action='PRICE_SET' ORDER BY id DESC LIMIT 1", String.class);
        assertThat(json.readTree(audit).path("version").asString()).isEqualTo("3");
        assertThat(audit).doesNotContain("password", "accessToken", "refreshToken", "purchaseCost");
    }

    @Test void barcodeAllocationPreservesExactIdentifiersAndRetainsInactiveUniqueness() throws Exception {
        Login admin = login("trade_admin"); String product = product(admin.access(), "BARCODE");
        assertStatus(request("PUT", path(product, "/prices"), price("99.5", null, "Configured sale price"), admin.access(), "\"0\""), 200);
        String other = product(admin.access(), "OTHER");
        var assigned = request("POST", path(product, "/barcodes"), manual("001Ab/9"), admin.access(), "\"1\"");
        assertStatus(assigned, 200); String barcodeId = data(assigned).path("barcode").path("id").asString();
        assertThat(data(assigned).path("barcode").path("barcode").asString()).isEqualTo("001Ab/9");
        assertThat(data(assigned).path("barcode").path("generated").asBoolean()).isFalse();
        var found = request("GET", lookup("001Ab/9"), null, admin.access(), null);
        assertStatus(found, 200); assertThat(data(found).path("sellingDetails").path("version").asString()).isEqualTo("2");
        assertThat(data(found).path("sellingDetails").path("currentPrice").path("productVersion").asString()).isEqualTo("1");
        assertCode(request("GET", lookup("001ab/9"), null, admin.access(), null), 404, "NOT_FOUND");
        assertCode(request("POST", path(other, "/barcodes/" + barcodeId + "/deactivate"), reason("Wrong product"), admin.access(), "\"0\""), 404, "NOT_FOUND");
        assertCode(request("POST", path(other, "/barcodes"), manual("001Ab/9"), admin.access(), "\"0\""), 409, "DUPLICATE_BARCODE");
        var disabled = request("POST", path(product, "/barcodes/" + barcodeId + "/deactivate"), reason("Label retired"), admin.access(), "\"2\"");
        assertStatus(disabled, 200); assertThat(data(disabled).path("version").asString()).isEqualTo("3");
        assertThat(data(disabled).path("barcode").path("active").asBoolean()).isFalse();
        long auditCount = audits();
        assertStatus(request("POST", path(product, "/barcodes/" + barcodeId + "/deactivate"), reason("Already retired"), admin.access(), "\"3\""), 200);
        assertThat(audits()).isEqualTo(auditCount);
        assertCode(request("GET", lookup("001Ab/9"), null, admin.access(), null), 404, "NOT_FOUND");
        assertCode(request("POST", path(other, "/barcodes"), manual("001Ab/9"), admin.access(), "\"0\""), 409, "DUPLICATE_BARCODE");
        assertStatus(request("POST", path(other, "/barcodes"), manual("001ab/9"), admin.access(), "\"0\""), 200);
        Map<String, Object> generated = new LinkedHashMap<>(); generated.put("mode", "GENERATE"); generated.put("barcode", null);
        var created = request("POST", path(product, "/barcodes"), generated, admin.access(), "\"3\"");
        assertStatus(created, 200); assertThat(data(created).path("barcode").path("barcode").asString()).matches("EM[A-F0-9]{32}");
        assertThat(data(created).path("barcode").path("generated").asBoolean()).isTrue();
        var details = request("GET", path(product, "/selling-details"), null, admin.access(), null);
        assertThat(data(details).path("currentPrice").path("retailPrice").asString()).isEqualTo("99.5000");
        assertThat(count("product_prices")).isEqualTo(1);
    }

    @Test void managerCanConfigureButCashierOnlySeesActiveCurrentSellingData() throws Exception {
        Login admin = login("trade_admin"); String product = product(admin.access(), "SCOPE");
        Login manager = staff("trade_manager", "MANAGER"), cashier = staff("trade_cashier", "CASHIER");
        assertStatus(request("PUT", path(product, "/prices"), price("40", "35", "Manager review"), manager.access(), "\"0\""), 200);
        String code = data(request("POST", path(product, "/barcodes"), manual("Scope001"), manager.access(), "\"1\"")).path("barcode").path("id").asString();
        assertStatus(request("GET", lookup("Scope001"), null, cashier.access(), null), 200);
        assertStatus(request("GET", path(product, "/selling-details"), null, cashier.access(), null), 200);
        assertStatus(request("GET", path(product, "/selling-details"), null, null, null), 401);
        assertStatus(request("GET", path(product, "/prices/history"), null, cashier.access(), null), 403);
        assertStatus(request("PUT", path(product, "/prices"), price("1", null, "Forbidden"), cashier.access(), "\"2\""), 403);
        assertStatus(request("POST", path(product, "/barcodes"), manual("Denied"), cashier.access(), "\"2\""), 403);
        assertStatus(request("GET", path(product, "/barcodes?active=false"), null, cashier.access(), null), 403);
        assertStatus(request("POST", path(product, "/barcodes/" + code + "/deactivate"), reason("Retired"), manager.access(), "\"2\""), 200);
        var cashierCodes = request("GET", path(product, "/barcodes"), null, cashier.access(), null);
        assertThat(data(cashierCodes).path("totalElements").asLong()).isZero();
        assertThat(data(request("GET", path(product, "/barcodes"), null, manager.access(), null)).path("totalElements").asLong()).isEqualTo(1);
        assertStatus(request("POST", "/products/" + product + "/deactivate", Map.of(), admin.access(), "\"3\""), 200);
        assertStatus(request("GET", path(product, "/selling-details"), null, cashier.access(), null), 404);
        assertStatus(request("GET", path(product, "/barcodes"), null, cashier.access(), null), 404);
        assertStatus(request("GET", path(product, "/selling-details"), null, manager.access(), null), 200);
        assertStatus(request("GET", path(product, "/prices/history"), null, manager.access(), null), 200);
        assertCode(request("PUT", path(product, "/prices"), price("1", null, "Inactive"), manager.access(), "\"4\""), 409, "RESOURCE_INACTIVE");
        assertStatus(request("POST", path(product, "/barcodes/" + code + "/deactivate"), reason("Safe no-op"), manager.access(), "\"4\""), 200);
    }

    @Test void inactiveReferencesHideLookupForEveryRoleAndBlockNewConfiguration() throws Exception {
        Login admin = login("trade_admin"); String product = product(admin.access(), "REFERENCE");
        Login cashier = staff("reference_cashier", "CASHIER");
        assertStatus(request("POST", path(product, "/barcodes"), manual("Reference001"), admin.access(), "\"0\""), 200);
        maintenance.update("UPDATE categories c JOIN products p ON p.category_id=c.id SET c.active=FALSE WHERE p.id=?", product);
        assertCode(request("GET", lookup("Reference001"), null, admin.access(), null), 404, "NOT_FOUND");
        assertStatus(request("GET", path(product, "/selling-details"), null, cashier.access(), null), 404);
        assertStatus(request("GET", path(product, "/selling-details"), null, admin.access(), null), 200);
        assertCode(request("PUT", path(product, "/prices"), price("1", null, "Inactive reference"), admin.access(), "\"1\""), 400, "INVALID_REFERENCE");
        assertCode(request("POST", path(product, "/barcodes"), manual("Reference002"), admin.access(), "\"1\""), 400, "INVALID_REFERENCE");
        assertThat(count("product_prices")).isZero(); assertThat(count("product_barcodes")).isEqualTo(1);
    }

    @Test void httpRejectsInvalidMoneyOwnershipAndQueriesWithoutWriting() throws Exception {
        Login admin = login("trade_admin"); String product = product(admin.access(), "VALIDATE");
        assertCode(request("PUT", path(product, "/prices"), price("1", null, "Missing version"), admin.access(), null), 428, "PRECONDITION_REQUIRED");
        assertCode(request("PUT", path(product, "/prices"), price("1", null, "Weak version"), admin.access(), "W/\"0\""), 400, "INVALID_REQUEST");
        for (Object retail : new Object[]{10, "1.00001", "1000000000000000", "01", "-1"}) {
            Map<String, Object> body = price("1", null, "Invalid amount"); body.put("retailPrice", retail);
            assertCode(request("PUT", path(product, "/prices"), body, admin.access(), "\"0\""), 400, "INVALID_REQUEST");
        }
        for (String field : List.of("shopId", "productUnitId", "createdBy", "currency", "purchaseCost")) {
            Map<String, Object> body = price("1", null, "Unknown field"); body.put(field, "1");
            assertCode(request("PUT", path(product, "/prices"), body, admin.access(), "\"0\""), 400, "INVALID_REQUEST");
        }
        assertCode(request("GET", lookup("001") + "&barcode=002", null, admin.access(), null), 400, "INVALID_REQUEST");
        assertCode(request("GET", path(product, "/selling-details?shopId=1"), null, admin.access(), null), 400, "INVALID_REQUEST");
        assertCode(request("GET", path(product, "/prices/history?active=true"), null, admin.access(), null), 400, "INVALID_REQUEST");
        assertCode(request("GET", path(product, "/barcodes?page=0&page=1"), null, admin.access(), null), 400, "INVALID_REQUEST");
        assertCode(request("POST", path(product, "/barcodes?shopId=1"), manual("001"), admin.access(), "\"0\""), 400, "INVALID_REQUEST");
        assertThat(count("product_prices")).isZero(); assertThat(count("product_barcodes")).isZero(); assertThat(audits()).isZero();
    }

    @Test void competingPriceAndBarcodeWritesCannotBothUseTheSameProductVersion() throws Exception {
        Login admin = login("trade_admin"); String product = product(admin.access(), "RACE");
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var price = pool.submit(() -> { start.await(); return request("PUT", path(product, "/prices"), price("10", null, "Racing price"), admin.access(), "\"0\""); });
            var code = pool.submit(() -> { start.await(); return request("POST", path(product, "/barcodes"), manual("Race001"), admin.access(), "\"0\""); });
            start.countDown();
            var results = List.of(price.get(10, TimeUnit.SECONDS), code.get(10, TimeUnit.SECONDS));
            assertThat(results.stream().map(HttpResponse::statusCode).toList()).containsExactlyInAnyOrder(200, 409);
            assertCode(results.stream().filter(value -> value.statusCode() == 409).findFirst().orElseThrow(), 409, "VERSION_CONFLICT");
        }
        assertThat(count("product_prices") + count("product_barcodes")).isEqualTo(1); assertThat(audits()).isEqualTo(1);
        assertThat(data(request("GET", path(product, "/selling-details"), null, admin.access(), null)).path("version").asString()).isEqualTo("1");
    }

    @Test void concurrentBarcodeDuplicatesAcrossProductsHaveOnlyOnePermanentAllocation() throws Exception {
        Login admin = login("trade_admin"); String first = product(admin.access(), "DUP_ONE"), second = product(admin.access(), "DUP_TWO");
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var one = pool.submit(() -> { start.await(); return request("POST", path(first, "/barcodes"), manual("Shared001"), admin.access(), "\"0\""); });
            var two = pool.submit(() -> { start.await(); return request("POST", path(second, "/barcodes"), manual("Shared001"), admin.access(), "\"0\""); });
            start.countDown();
            var results = List.of(one.get(10, TimeUnit.SECONDS), two.get(10, TimeUnit.SECONDS));
            assertThat(results.stream().map(HttpResponse::statusCode).toList()).containsExactlyInAnyOrder(200, 409);
            assertCode(results.stream().filter(value -> value.statusCode() == 409).findFirst().orElseThrow(), 409, "DUPLICATE_BARCODE");
        }
        assertThat(count("product_barcodes")).isEqualTo(1); assertThat(audits()).isEqualTo(1);
        assertThat(maintenance.queryForObject("SELECT SUM(version) FROM products", Long.class)).isEqualTo(1);
    }

    @Test void auditFailureRollsBackRevisionAssignmentDeactivationAndProductVersion() throws Exception {
        Login admin = login("trade_admin"); String product = product(admin.access(), "AUDIT");
        var allocated = request("POST", path(product, "/barcodes"), manual("Audit001"), admin.access(), "\"0\"");
        String barcode = data(allocated).path("barcode").path("id").asString();
        maintenance.execute("CREATE TRIGGER trade_audit_rejection BEFORE INSERT ON audit_logs FOR EACH ROW "
                + "BEGIN IF NEW.action IN ('PRICE_SET','BARCODE_ASSIGN','BARCODE_DEACTIVATE') THEN "
                + "SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Disposable trade audit rejection'; END IF; END");
        try {
            for (var response : List.of(
                    request("PUT", path(product, "/prices"), price("50", null, "Must roll back"), admin.access(), "\"1\""),
                    request("POST", path(product, "/barcodes"), manual("Audit002"), admin.access(), "\"1\""),
                    request("POST", path(product, "/barcodes/" + barcode + "/deactivate"), reason("Must roll back"), admin.access(), "\"1\""))) {
                assertCode(response, 503, "TRADE_STORE_UNAVAILABLE");
                assertThat(response.body()).doesNotContain("Disposable trade audit rejection", "INSERT INTO", "jdbc:");
            }
        } finally { maintenance.execute("DROP TRIGGER IF EXISTS trade_audit_rejection"); }
        assertThat(count("product_prices")).isZero(); assertThat(count("product_barcodes")).isEqualTo(1); assertThat(audits()).isEqualTo(1);
        assertThat(maintenance.queryForObject("SELECT active FROM product_barcodes WHERE id=?", Boolean.class, barcode)).isTrue();
        assertThat(data(request("GET", path(product, "/selling-details"), null, admin.access(), null)).path("version").asString()).isEqualTo("1");
    }

    @Test void revocationWaitsForTheAuthorizedTradeTransactionAndOldPrincipalCannotWriteAgain() throws Exception {
        Login admin = login("trade_admin"); String product = product(admin.access(), "REVOKE");
        CountDownLatch authorized = new CountDownLatch(1), release = new CountDownLatch(1), revokeStarted = new CountDownLatch(1);
        AuthOperations paused = observedAuth(authorized, release);
        TradeService held = new TradeService(runtime, paused, json, clock, transactions);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var write = pool.submit(() -> held.setPrices(admin.principal(), Long.parseLong(product), 0, priceInput(), "trade-authorized"));
            assertThat(authorized.await(5, TimeUnit.SECONDS)).isTrue();
            var revoke = pool.submit(() -> { revokeStarted.countDown(); auth.logoutAll(admin.principal(), "trade-revoke"); });
            assertThat(revokeStarted.await(5, TimeUnit.SECONDS)).isTrue();
            try { assertThatThrownBy(() -> revoke.get(150, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class); }
            finally { release.countDown(); }
            assertThat(write.get(5, TimeUnit.SECONDS).version()).isEqualTo("1"); revoke.get(5, TimeUnit.SECONDS);
        } finally { release.countDown(); }
        assertThatThrownBy(() -> trade.setPrices(admin.principal(), Long.parseLong(product), 1, priceInput(), "trade-after-revoke"))
                .isInstanceOfSatisfying(AuthFailure.class, failure -> assertThat(failure.status()).isEqualTo(401));
        assertStatus(request("GET", path(product, "/selling-details"), null, admin.access(), null), 401);
        assertThat(count("product_prices")).isEqualTo(1);
    }

    @Test void sharedReadFenceWaitsAndReturnsMatchingCommittedPriceAndProductVersion() throws Exception {
        Login admin = login("trade_admin"); String product = product(admin.access(), "READ_FENCE");
        CountDownLatch authorized = new CountDownLatch(1);
        TradeService observed = new TradeService(runtime, observedAuth(authorized, null), json, clock, transactions);
        long unit = maintenance.queryForObject("SELECT id FROM product_units WHERE product_id=?", Long.class, product);
        try (var connection = flyway.getConfiguration().getDataSource().getConnection(); var pool = Executors.newSingleThreadExecutor()) {
            connection.setAutoCommit(false);
            try {
                try (var statement = connection.createStatement(); var fence = statement.executeQuery("SELECT id FROM catalog_write_lock WHERE id=1 FOR UPDATE")) {
                    assertThat(fence.next()).isTrue();
                }
                var read = pool.submit(() -> observed.sellingDetails(admin.principal(), Long.parseLong(product)));
                assertThat(authorized.await(5, TimeUnit.SECONDS)).isTrue();
                assertThatThrownBy(() -> read.get(150, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
                try (var statement = connection.prepareStatement("UPDATE products SET version=1 WHERE id=?")) {
                    statement.setString(1, product); statement.executeUpdate();
                }
                try (var statement = connection.prepareStatement("INSERT INTO product_prices (shop_id,product_unit_id,product_version,retail_amount,tax_basis,reason,created_at,created_by) VALUES (?,?,1,12.3456,'EXCLUSIVE','Coherent read fixture',CURRENT_TIMESTAMP(6),?)")) {
                    statement.setLong(1, admin.principal().shopId()); statement.setLong(2, unit); statement.setLong(3, admin.principal().userId()); statement.executeUpdate();
                }
                connection.commit();
                var result = read.get(5, TimeUnit.SECONDS);
                assertThat(result.version()).isEqualTo("1"); assertThat(result.product().version()).isEqualTo("1");
                assertThat(result.currentPrice().productVersion()).isEqualTo("1"); assertThat(result.currentPrice().retailPrice()).isEqualTo("12.3456");
            } finally { connection.rollback(); }
        }
    }

    @Test void sessionExpiringWhileQueuedForTheFenceCannotCommitTradeData() throws Exception {
        Login admin = login("trade_admin"); String product = product(admin.access(), "EXPIRE");
        AtomicReference<Instant> current = new AtomicReference<>(clock.instant());
        Clock controlled = new Clock() {
            @Override public ZoneId getZone() { return clock.getZone(); }
            @Override public Clock withZone(ZoneId zone) { return Clock.fixed(current.get(), zone); }
            @Override public Instant instant() { return current.get(); }
        };
        CountDownLatch authorized = new CountDownLatch(1);
        TradeService timed = new TradeService(runtime, observedAuth(authorized, null), json, controlled, transactions);
        try (var connection = flyway.getConfiguration().getDataSource().getConnection(); var pool = Executors.newSingleThreadExecutor()) {
            connection.setAutoCommit(false);
            try {
                try (var statement = connection.createStatement(); var fence = statement.executeQuery("SELECT id FROM catalog_write_lock WHERE id=1 FOR UPDATE")) {
                    assertThat(fence.next()).isTrue();
                }
                var write = pool.submit(() -> timed.setPrices(admin.principal(), Long.parseLong(product), 0, priceInput(), "trade-expired"));
                assertThat(authorized.await(5, TimeUnit.SECONDS)).isTrue();
                current.set(admin.principal().sessionExpiresAt()); connection.commit();
                assertThatThrownBy(() -> write.get(5, TimeUnit.SECONDS)).hasCauseInstanceOf(AuthFailure.class)
                        .satisfies(failure -> assertThat(((AuthFailure) failure.getCause()).status()).isEqualTo(401));
            } finally { connection.rollback(); }
        }
        assertThat(count("product_prices")).isZero(); assertThat(audits()).isZero();
    }

    @Test void largeRevisionBarcodeAndProductVersionsRemainExactAndExhaustedVersionsFailClosed() throws Exception {
        Login admin = login("trade_admin"); String product = product(admin.access(), "BIGINT"); long big = 9_007_199_254_740_993L;
        long unit = maintenance.queryForObject("SELECT id FROM product_units WHERE product_id=?", Long.class, product);
        maintenance.update("UPDATE products SET version=? WHERE id=?", big, product);
        maintenance.update("INSERT INTO product_prices (id,shop_id,product_unit_id,product_version,retail_amount,tax_basis,reason,created_at,created_by) VALUES (?,?,?,?,1.2345,'INCLUSIVE','Large ID fixture',CURRENT_TIMESTAMP(6),?)",
                big, admin.principal().shopId(), unit, big, admin.principal().userId());
        maintenance.update("INSERT INTO product_barcodes (id,product_unit_id,barcode,`generated`,created_at,created_by) VALUES (?,?,'Big001',FALSE,CURRENT_TIMESTAMP(6),?)",
                big, unit, admin.principal().userId());
        var found = request("GET", lookup("Big001"), null, admin.access(), null);
        assertStatus(found, 200); assertThat(data(found).path("barcode").path("id").asString()).isEqualTo(Long.toString(big));
        assertThat(data(found).path("sellingDetails").path("version").asString()).isEqualTo(Long.toString(big));
        assertThat(data(found).path("sellingDetails").path("currentPrice").path("id").asString()).isEqualTo(Long.toString(big));
        var changed = request("PUT", path(product, "/prices"), price("2", null, "Large version update"), admin.access(), "\"" + big + "\"");
        assertStatus(changed, 200); assertThat(data(changed).path("version").asString()).isEqualTo(Long.toString(big + 1));
        maintenance.update("UPDATE products SET version=? WHERE id=?", Long.MAX_VALUE, product);
        assertCode(request("PUT", path(product, "/prices"), price("3", null, "Overflow blocked"), admin.access(), "\"" + Long.MAX_VALUE + "\""), 409, "VERSION_CONFLICT");
        assertThat(count("product_prices")).isEqualTo(2);
        String deactivate = path(product, "/barcodes/" + big + "/deactivate");
        assertCode(request("POST", deactivate, reason("Version exhausted"), admin.access(), "\"" + Long.MAX_VALUE + "\""), 409, "VERSION_CONFLICT");
        assertThat(maintenance.queryForObject("SELECT active FROM product_barcodes WHERE id=?", Boolean.class, big)).isTrue();
        maintenance.update("UPDATE product_barcodes SET active=FALSE,deactivated_at=CURRENT_TIMESTAMP(6),deactivated_by=?,deactivation_reason='Already retired fixture' WHERE id=?",
                admin.principal().userId(), big);
        long before = audits();
        var noop = request("POST", deactivate, reason("Matching inactive no-op"), admin.access(), "\"" + Long.MAX_VALUE + "\"");
        assertStatus(noop, 200); assertThat(data(noop).path("version").asString()).isEqualTo(Long.toString(Long.MAX_VALUE));
        assertThat(data(noop).path("barcode").path("active").asBoolean()).isFalse();
        assertThat(noop.headers().firstValue("ETag")).contains("\"" + Long.MAX_VALUE + "\"");
        assertThat(audits()).isEqualTo(before);
    }

    private String product(String token, String sku) throws Exception {
        String category = id(request("POST", "/categories", Map.of("name", "Category " + sku), token, null));
        String tax = id(request("POST", "/tax-rates", Map.of("code", "TAX_" + sku, "rate", "0", "effectiveFrom", "2026-01-01"), token, null));
        String unit = maintenance.queryForObject("SELECT CAST(id AS CHAR) FROM units WHERE code='PCS'", String.class);
        return id(request("POST", "/products", Map.of("sku", sku, "name", "Product " + sku, "categoryId", category,
                "baseUnitId", unit, "taxRateId", tax, "warrantyMonths", 12), token, null));
    }
    private Login staff(String username, String role) throws Exception {
        maintenance.update("INSERT INTO users (username,password_hash,display_name) VALUES (?,?,?)", username, passwords.encode(PASSWORD), "Selling fixture " + role);
        maintenance.update("INSERT INTO user_roles (user_id,role_id) SELECT u.id,r.id FROM users u CROSS JOIN roles r WHERE u.username=? AND r.code=?", username, role);
        return login(username);
    }
    private Login login(String username) throws Exception {
        HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).connectTimeout(Duration.ofSeconds(5)).build();
        var csrf = client.send(HttpRequest.newBuilder(uri("/auth/csrf")).GET().build(), HttpResponse.BodyHandlers.ofString());
        var response = client.send(HttpRequest.newBuilder(uri("/auth/login")).header("Origin", AuthTestSupport.ORIGIN)
                .header("X-CSRF-Token", data(csrf).path("token").asString()).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of("username", username, "password", PASSWORD)))).build(), HttpResponse.BodyHandlers.ofString());
        assertStatus(response, 200);
        long user = maintenance.queryForObject("SELECT id FROM users WHERE username=?", Long.class, username);
        String family = maintenance.queryForObject("SELECT family_id FROM auth_sessions WHERE user_id=? AND revoked_at IS NULL ORDER BY id DESC LIMIT 1", String.class, user);
        long shop = maintenance.queryForObject("SELECT id FROM shops", Long.class);
        return new Login(data(response).path("accessToken").asString(), auth.authenticate(user, family, shop, 0));
    }
    private AuthOperations observedAuth(CountDownLatch authorized, CountDownLatch release) {
        AuthOperations observed = mock(AuthOperations.class);
        when(observed.authenticate(anyLong(), anyString(), anyLong(), anyLong())).thenAnswer(invocation -> {
            AuthPrincipal live = auth.authenticate(invocation.getArgument(0), invocation.getArgument(1), invocation.getArgument(2), invocation.getArgument(3));
            authorized.countDown();
            if (release != null && !release.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Fixture barrier timed out");
            return live;
        });
        return observed;
    }
    private TradeModels.PriceInput priceInput() { return TradeValidation.price(json.valueToTree(price("10", null, "Authorized change"))); }
    private static Map<String, Object> price(String retail, String wholesale, String reason) {
        Map<String, Object> body = new LinkedHashMap<>(); body.put("retailPrice", retail); body.put("wholesalePrice", wholesale);
        body.put("taxBasis", "EXCLUSIVE"); body.put("reason", reason); return body;
    }
    private static Map<String, Object> manual(String barcode) { return Map.of("mode", "MANUAL", "barcode", barcode); }
    private static Map<String, Object> reason(String reason) { return Map.of("reason", reason); }
    private static String path(String product, String suffix) { return "/products/" + product + suffix; }
    private static String lookup(String barcode) { return "/barcodes/lookup?barcode=" + URLEncoder.encode(barcode, StandardCharsets.UTF_8); }
    private HttpResponse<String> request(String method, String path, Object body, String token, String match) throws Exception {
        var builder = HttpRequest.newBuilder(uri(path)).timeout(Duration.ofSeconds(10));
        if (token != null) builder.header("Authorization", "Bearer " + token);
        if (match != null) builder.header("If-Match", match);
        if (body != null) builder.header("Content-Type", "application/json");
        builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        return HttpClient.newHttpClient().send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }
    private URI uri(String path) { return URI.create("http://127.0.0.1:" + port + "/api/v1" + path); }
    private JsonNode data(HttpResponse<String> response) { return json.readTree(response.body()).path("data"); }
    private String id(HttpResponse<String> response) { assertStatus(response, 200); return data(response).path("id").asString(); }
    private void assertStatus(HttpResponse<String> response, int status) { assertThat(response.statusCode()).as("HTTP status").isEqualTo(status); }
    private void assertCode(HttpResponse<String> response, int status, String code) {
        assertStatus(response, status); assertThat(json.readTree(response.body()).path("code").asString()).isEqualTo(code);
    }
    private long count(String table) { return maintenance.queryForObject("SELECT COUNT(*) FROM " + table, Long.class); }
    private long audits() { return maintenance.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE action IN ('PRICE_SET','BARCODE_ASSIGN','BARCODE_DEACTIVATE')", Long.class); }
    private record Login(String access, AuthPrincipal principal) { @Override public String toString() { return "TradeLogin[redacted]"; } }
}
