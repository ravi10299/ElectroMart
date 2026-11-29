package com.electromart.maintenance;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.UUID;
import com.electromart.auth.AuthFailure;
import com.electromart.auth.PasswordService;
import org.flywaydb.core.Flyway;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Local maintenance capability, deliberately not a web application bean. */
public final class BootstrapService {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final PasswordService passwords;
    private final Clock clock;

    public BootstrapService(Flyway flyway, PasswordService passwords, Clock clock) {
        var source = flyway.getConfiguration().getDataSource();
        this.jdbc = new JdbcTemplate(source);
        this.transactions = new TransactionTemplate(new JdbcTransactionManager(source));
        this.passwords = passwords;
        this.clock = clock;
    }

    public BootstrapResult provision(String username, String password, String displayName,
            String shopCode, String shopName, String address) {
        String canonical = PasswordService.canonicalUsername(username);
        requireText(displayName, 150, "Display name");
        requireText(shopName, 150, "Shop name");
        requireText(address, 2000, "Shop address");
        if (shopCode == null || !shopCode.matches("[A-Z0-9][A-Z0-9_-]{0,49}"))
            throw new AuthFailure(400, "VALIDATION_ERROR", "Shop code must contain 1 to 50 uppercase ASCII letters, digits, underscores or hyphens.");
        String hash = passwords.encode(password);
        try {
            return transactions.execute(status -> {
                Long role = jdbc.queryForObject("SELECT id FROM roles WHERE code='ADMIN' FOR UPDATE", Long.class);
                jdbc.queryForList("SELECT id FROM users ORDER BY id FOR UPDATE", Long.class);
                Integer admins = jdbc.queryForObject("SELECT COUNT(*) FROM user_roles WHERE role_id=?", Integer.class, role);
                if (admins == null || admins > 0)
                    throw new AuthFailure(409, "ADMIN_ALREADY_EXISTS", "An administrator already exists. Bootstrap is closed.");
                var shops = jdbc.queryForList("SELECT id,code FROM shops ORDER BY id FOR UPDATE");
                if (shops.size() > 1 || (shops.size() == 1 && !shopCode.equals(shops.getFirst().get("code"))))
                    throw new AuthFailure(409, "SHOP_ALREADY_CONFIGURED", "Use the existing single shop configuration.");
                if (jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE username=?", Integer.class, canonical) != 0)
                    throw new AuthFailure(409, "USERNAME_EXISTS", "That username is already provisioned.");
                Timestamp now = Timestamp.from(clock.instant());
                long userId = insert("INSERT INTO users(username,password_hash,display_name,created_at,updated_at) VALUES (?,?,?,?,?)",
                        canonical, hash, displayName, now, now);
                jdbc.update("INSERT INTO user_roles(user_id,role_id,created_at) VALUES (?,?,?)", userId, role, now);
                long shopId;
                if (shops.isEmpty()) {
                    shopId = insert("INSERT INTO shops(code,name,address,created_by,updated_by,created_at,updated_at) VALUES (?,?,?,?,?,?,?)",
                            shopCode, shopName, address, userId, userId, now, now);
                } else shopId = ((Number) shops.getFirst().get("id")).longValue();
                jdbc.update("INSERT INTO audit_logs(shop_id,actor_id,action,outcome,entity_type,entity_id,correlation_id,details,occurred_at) "
                        + "VALUES (?,?,'ADMIN_BOOTSTRAP','SUCCESS','USER',?,?,'{\"method\":\"local-maintenance\"}',?)",
                        shopId, userId, userId, UUID.randomUUID().toString(), now);
                return new BootstrapResult(userId, shopId, canonical);
            });
        } catch (DataAccessException exception) { throw AuthFailure.unavailable(); }
    }

    private long insert(String sql, Object... arguments) {
        var keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < arguments.length; i++) statement.setObject(i + 1, arguments[i]);
            return statement;
        }, keys);
        if (keys.getKey() == null) throw new IllegalStateException("Provisioning did not create an identifier.");
        return keys.getKey().longValue();
    }

    private static void requireText(String text, int max, String label) {
        if (text == null || text.isBlank() || text.codePointCount(0,text.length()) > max
                || text.codePoints().anyMatch(c -> Character.isISOControl(c) || c >= 0xD800 && c <= 0xDFFF))
            throw new AuthFailure(400, "VALIDATION_ERROR", label + " is required and must be valid single-line text within its length limit.");
    }

    public record BootstrapResult(long userId, long shopId, String username) {}
}
