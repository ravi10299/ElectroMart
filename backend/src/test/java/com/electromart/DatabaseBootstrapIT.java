package com.electromart;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Real-MySQL checks, explicitly enabled with mvn -Pmysql-it verify. */
@org.springframework.test.context.ActiveProfiles("local")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DatabaseBootstrapIT {

    @Autowired DataSource dataSource;
    @Autowired Flyway flyway;
    @Autowired ApplicationContext context;
    @Value("${local.server.port}") int port;

    @DynamicPropertySource
    static void configureDisposableDatabase(DynamicPropertyRegistry registry) {
        AuthTestSupport.configure(registry);
    }

    @Test
    void applicationStartsWithMySqlAndExposesOnlyMinimalHealth() throws Exception {
        var client = HttpClient.newHttpClient();
        var health = client.send(HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + port + "/actuator/health")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(health.statusCode()).isEqualTo(200);
        assertThat(health.body()).isEqualTo("{\"status\":\"UP\"}");
        assertThat(health.headers().firstValue("Cache-Control")).hasValueSatisfying(
                value -> assertThat(value).contains("no-store"));
        var blocked = client.send(HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + port + "/api/v1/users")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(blocked.statusCode()).isEqualTo(401);
        assertThat(context.getBeansOfType(UserDetailsService.class)).isEmpty();
    }

    @Test
    void migrationsAreRepeatableWithoutCreatingDefaultAccounts() {
        var jdbc = new JdbcTemplate(dataSource);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE success = 1", Integer.class))
                .isEqualTo(6);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM roles", Integer.class)).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM shops", Integer.class)).isZero();
        assertThat(jdbc.queryForList("SELECT code FROM units ORDER BY code", String.class))
                .containsExactly("BOX", "MTR", "PCS");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM products", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM product_prices", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM product_barcodes", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM stock_balances", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM stock_adjustments", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM stock_movements", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM suppliers", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM goods_receipts", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM goods_receipt_lines", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT id FROM catalog_write_lock", Long.class)).isEqualTo(1L);
        flyway.validate();
        assertThat(flyway.migrate().migrationsExecuted).isZero();
    }

    @Test
    void seedGrantsPreserveSensitiveRoleBoundaries() {
        var jdbc = new JdbcTemplate(dataSource);
        assertThat(hasGrant(jdbc, "ADMIN", "reports:profit")).isTrue();
        assertThat(hasGrant(jdbc, "MANAGER", "costs:read")).isTrue();
        assertThat(hasGrant(jdbc, "MANAGER", "reports:profit")).isFalse();
        assertThat(hasGrant(jdbc, "MANAGER", "sales:cost:read")).isFalse();
        assertThat(hasGrant(jdbc, "CASHIER", "customers:create")).isTrue();
        assertThat(hasGrant(jdbc, "CASHIER", "customers:write")).isFalse();
        assertThat(hasGrant(jdbc, "CASHIER", "payments:collect")).isTrue();
        assertThat(hasGrant(jdbc, "CASHIER", "payments:write")).isFalse();
        assertThat(hasGrant(jdbc, "CASHIER", "costs:read")).isFalse();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM permissions WHERE code = 'roles:write'", Integer.class)).isZero();
    }

    @Test
    void databaseRejectsRoleStackingAndCrossUserRefreshTokens() throws Exception {
        try (Connection connection = flyway.getConfiguration().getDataSource().getConnection()) {
            connection.setAutoCommit(false);
            try {
                long user = insert(connection, "INSERT INTO users(username,password_hash,display_name) "
                        + "VALUES ('fixture_one','non-credential-test-hash','Fixture one')");
                long other = insert(connection, "INSERT INTO users(username,password_hash,display_name) "
                        + "VALUES ('fixture_two','non-credential-test-hash','Fixture two')");
                long shop = insert(connection, "INSERT INTO shops(code,name,address) "
                        + "VALUES ('FIXTURE','Fixture shop','Test address')");
                execute(connection, "INSERT INTO user_roles(user_id,role_id) SELECT " + user
                        + ", id FROM roles WHERE code = 'CASHIER'");
                assertThatThrownBy(() -> execute(connection,
                        "INSERT INTO user_roles(user_id,role_id) SELECT " + user
                                + ", id FROM roles WHERE code = 'MANAGER'"))
                        .isInstanceOfSatisfying(SQLException.class,
                                exception -> assertThat(exception.getErrorCode()).isEqualTo(1062));
                String family = UUID.randomUUID().toString();
                execute(connection, "INSERT INTO auth_sessions(family_id,user_id,shop_id,security_version,"
                        + "created_at,expires_at) VALUES ('" + family + "'," + user + "," + shop
                        + ",0,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)+INTERVAL 7 DAY)");
                assertThatThrownBy(() -> execute(connection,
                        "INSERT INTO refresh_tokens(user_id,token_hash,family_id,created_at,expires_at) "
                                + "VALUES (" + other + ",UNHEX(SHA2('fixture-token',256)),'" + family
                                + "',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)+INTERVAL 1 DAY)"))
                        .isInstanceOfSatisfying(SQLException.class,
                                exception -> assertThat(exception.getErrorCode()).isEqualTo(1452));
                assertThatThrownBy(() -> execute(connection,
                        "INSERT INTO auth_sessions(family_id,user_id,shop_id,security_version,"
                                + "created_at,expires_at) VALUES ('" + UUID.randomUUID() + "'," + user + ","
                                + shop + ",0,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)+INTERVAL 8 DAY)"))
                        .isInstanceOfSatisfying(SQLException.class,
                                exception -> assertThat(exception.getErrorCode()).isEqualTo(3819));
            }
            finally {
                connection.rollback();
            }
        }
    }

    @Test
    void runtimeAccountCannotMutateAuditOrPriceHistoryOrDeleteBarcodes() throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            for (String sql : java.util.List.of("DELETE FROM audit_logs WHERE 1 = 0",
                    "UPDATE product_prices SET retail_amount = 1 WHERE 1 = 0",
                    "DELETE FROM product_prices WHERE 1 = 0", "DELETE FROM product_barcodes WHERE 1 = 0",
                    "UPDATE stock_movements SET quantity_delta=1 WHERE 1=0",
                    "DELETE FROM stock_movements WHERE 1=0",
                    "DELETE FROM stock_adjustments WHERE 1=0",
                    "UPDATE goods_receipts SET total_cost=0 WHERE 1=0",
                    "DELETE FROM goods_receipts WHERE 1=0",
                    "DELETE FROM goods_receipt_lines WHERE 1=0")) {
                assertThatThrownBy(() -> execute(connection, sql))
                        .isInstanceOfSatisfying(SQLException.class,
                                exception -> assertThat(exception.getErrorCode()).isEqualTo(1142));
            }
        }
    }

    private static boolean hasGrant(JdbcTemplate jdbc, String role, String permission) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM role_permissions rp "
                        + "JOIN roles r ON r.id=rp.role_id JOIN permissions p ON p.id=rp.permission_id "
                        + "WHERE r.code=? AND p.code=?", Integer.class, role, permission) == 1;
    }

    private static void execute(Connection connection, String sql) throws SQLException {
        try (var statement = connection.createStatement()) {
            statement.executeUpdate(sql);
        }
    }

    private static long insert(Connection connection, String sql) throws SQLException {
        try (var statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.executeUpdate();
            try (var keys = statement.getGeneratedKeys()) {
                if (!keys.next()) throw new SQLException("Fixture insert did not return a key");
                return keys.getLong(1);
            }
        }
    }
}
