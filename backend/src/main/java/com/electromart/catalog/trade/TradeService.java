package com.electromart.catalog.trade;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;
import com.electromart.auth.AuthFailure;
import com.electromart.auth.AuthOperations;
import com.electromart.auth.AuthPrincipal;
import com.electromart.catalog.CatalogModels.Product;
import com.electromart.catalog.trade.TradeModels.*;

/** Base-unit selling configuration. Every operation holds fresh authorization and a coherent catalogue fence. */
@Service
public class TradeService {
    private static final long MAX_SAFE_INTEGER = 9_007_199_254_740_991L;
    private static final String PRODUCT_SQL = "SELECT p.id,p.sku,p.name,p.category_id,c.name AS category_name,"
            + "p.brand_id,b.name AS brand_name,p.base_unit_id,u.code AS base_unit_code,u.name AS base_unit_name,"
            + "u.fractional,p.tax_rate_id,t.code AS tax_rate_code,t.rate AS tax_rate,p.hsn,p.warranty_months,p.active,p.version,"
            + "(c.active=TRUE AND u.active=TRUE AND t.active=TRUE AND (b.id IS NULL OR b.active=TRUE)) AS references_active,"
            + "pu.id AS product_unit_id,pu.factor FROM products p JOIN categories c ON c.id=p.category_id "
            + "LEFT JOIN brands b ON b.id=p.brand_id JOIN units u ON u.id=p.base_unit_id "
            + "JOIN tax_rates t ON t.id=p.tax_rate_id LEFT JOIN product_units pu ON pu.product_id=p.id AND pu.unit_id=p.base_unit_id "
            + "WHERE p.id=?";
    private static final String PRICE_COLUMNS = "id,product_version,retail_amount,wholesale_amount,tax_basis,created_at";
    private static final String BARCODE_COLUMNS = "id,barcode,`generated`,active,created_at,deactivated_at";
    private final JdbcTemplate jdbc;
    private final AuthOperations auth;
    private final ObjectMapper json;
    private final Clock clock;
    private final TransactionTemplate transaction;

    public TradeService(JdbcTemplate jdbc, AuthOperations auth, ObjectMapper json, Clock clock,
                        PlatformTransactionManager manager) {
        this.jdbc = jdbc; this.auth = auth; this.json = json; this.clock = clock;
        transaction = new TransactionTemplate(manager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        transaction.setTimeout(15);
    }

    public SellingDetails sellingDetails(AuthPrincipal actor, long productId) {
        return run(actor, false, false, null, current -> details(current, visibleProduct(current, productId)));
    }

    public SellingDetails setPrices(AuthPrincipal actor, long productId, long expected, PriceInput input, String correlation) {
        return run(actor, true, true, null, current -> {
            ProductRow before = editableProduct(productId, expected, true);
            PriceSnapshot previous = currentPrice(current.shopId(), before.unitId());
            long next = bump(current, before);
            insert("INSERT INTO product_prices (shop_id,product_unit_id,product_version,currency,retail_amount,"
                            + "wholesale_amount,tax_basis,reason,created_at,created_by) VALUES (?,?,?,'INR',?,?,?,?,?,?)",
                    current.shopId(), before.unitId(), next, input.retailPrice(), input.wholesalePrice(),
                    input.taxBasis().name(), input.reason(), now(), current.userId());
            SellingDetails after = details(current, requireProduct(productId));
            audit(current, before, "PRICE_SET", previous, after.currentPrice(), next, input.reason(), correlation);
            return after;
        });
    }

    public TradePage<PriceRevision> history(AuthPrincipal actor, long productId, Query query) {
        return run(actor, true, false, null, current -> {
            ProductRow product = requireProduct(productId);
            long total = count("SELECT COUNT(*) FROM product_prices WHERE shop_id=? AND product_unit_id=?",
                    current.shopId(), product.unitId());
            List<PriceRevision> rows = jdbc.query("SELECT pp.id,pp.product_version,pp.retail_amount,pp.wholesale_amount,"
                            + "pp.tax_basis,pp.created_at,pp.reason,pp.created_by,u.display_name AS actor_name "
                            + "FROM product_prices pp JOIN users u ON u.id=pp.created_by "
                            + "WHERE pp.shop_id=? AND pp.product_unit_id=? ORDER BY pp.id DESC LIMIT ? OFFSET ?",
                    (rs, row) -> new PriceRevision(rs.getString("id"), rs.getString("product_version"),
                            amount(rs, "retail_amount"), amount(rs, "wholesale_amount"),
                            TaxBasis.valueOf(rs.getString("tax_basis")), rs.getTimestamp("created_at").toInstant(),
                            rs.getString("reason"), rs.getString("created_by"), rs.getString("actor_name")),
                    current.shopId(), product.unitId(), query.size(), (long) query.page() * query.size());
            return new TradePage<>(rows, query.page(), query.size(), total, product.product().version());
        });
    }

    public TradePage<BarcodeRecord> barcodes(AuthPrincipal actor, long productId, Query query) {
        return run(actor, false, false, null, current -> {
            Boolean active = query.active();
            if (cashier(current)) {
                if (Boolean.FALSE.equals(active)) throw forbidden();
                active = true;
            }
            ProductRow product = visibleProduct(current, productId);
            String where = " WHERE product_unit_id=?" + (active == null ? "" : " AND active=?");
            List<Object> args = new ArrayList<>();
            args.add(product.unitId());
            if (active != null) args.add(active);
            long total = count("SELECT COUNT(*) FROM product_barcodes" + where, args.toArray());
            args.add(query.size()); args.add((long) query.page() * query.size());
            List<BarcodeRecord> rows = jdbc.query("SELECT " + BARCODE_COLUMNS + " FROM product_barcodes"
                    + where + " ORDER BY id DESC LIMIT ? OFFSET ?", BARCODE_MAPPER, args.toArray());
            return new TradePage<>(rows, query.page(), query.size(), total, product.product().version());
        });
    }

    public BarcodeMutation assignBarcode(AuthPrincipal actor, long productId, long expected,
                                         BarcodeInput input, String correlation) {
        return run(actor, true, true, "DUPLICATE_BARCODE", current -> {
            ProductRow product = editableProduct(productId, expected, true);
            boolean generated = input.mode() == BarcodeMode.GENERATE;
            String barcode = generated ? "EM" + UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.ROOT)
                    : input.barcode();
            long id = insert("INSERT INTO product_barcodes (product_unit_id,barcode,`generated`,active,created_at,created_by) "
                            + "VALUES (?,?,?,TRUE,?,?)", product.unitId(), barcode, generated, now(), current.userId());
            long next = bump(current, product);
            BarcodeRecord after = requireBarcode(product.unitId(), id);
            audit(current, product, "BARCODE_ASSIGN", null, after, next, null, correlation);
            return new BarcodeMutation(Long.toString(next), after);
        });
    }

    public BarcodeMutation deactivateBarcode(AuthPrincipal actor, long productId, long barcodeId, long expected,
                                             DeactivateInput input, String correlation) {
        return run(actor, true, true, null, current -> {
            ProductRow product = editableProduct(productId, expected, false);
            BarcodeRecord before = requireBarcode(product.unitId(), barcodeId);
            if (!before.active()) return new BarcodeMutation(product.product().version(), before);
            jdbc.update("UPDATE product_barcodes SET active=FALSE,deactivated_at=?,deactivated_by=?,deactivation_reason=? "
                            + "WHERE id=? AND product_unit_id=?", now(), current.userId(), input.reason(), barcodeId, product.unitId());
            long next = bump(current, product);
            BarcodeRecord after = requireBarcode(product.unitId(), barcodeId);
            audit(current, product, "BARCODE_DEACTIVATE", before, after, next, input.reason(), correlation);
            return new BarcodeMutation(Long.toString(next), after);
        });
    }

    public BarcodeLookup lookup(AuthPrincipal actor, String barcode) {
        return run(actor, false, false, null, current -> {
            List<BarcodeLocator> matches = jdbc.query("SELECT b.id,pu.product_id FROM product_barcodes b "
                            + "JOIN product_units pu ON pu.id=b.product_unit_id WHERE b.barcode=? AND b.active=TRUE",
                    (rs, row) -> new BarcodeLocator(rs.getLong("id"), rs.getLong("product_id")), barcode);
            if (matches.size() != 1) throw notFound();
            BarcodeLocator match = matches.getFirst();
            ProductRow product = requireProduct(match.productId());
            if (!product.product().active() || !product.referencesActive()) throw notFound();
            BarcodeRecord allocation = requireBarcode(product.unitId(), match.id());
            if (!allocation.active()) throw notFound();
            return new BarcodeLookup(allocation, details(current, product));
        });
    }

    private <T> T run(AuthPrincipal actor, boolean management, boolean write, String duplicate,
                      Function<AuthPrincipal, T> work) {
        try {
            T result = transaction.execute(status -> {
                if (actor == null) throw AuthFailure.unauthenticated();
                // REQUIRED joins this transaction and retains user -> session shared locks through commit.
                AuthPrincipal current = auth.authenticate(actor.userId(), actor.sessionId(), actor.shopId(), actor.securityVersion());
                if (current.mustChangePassword()) throw new AuthFailure(403, "PASSWORD_CHANGE_REQUIRED", "Change your password before continuing.");
                if (!current.permissions().contains(management ? "products:write" : "products:read")
                        || management && !Set.of("ADMIN", "MANAGER").contains(current.role())) throw forbidden();
                // Shared reads keep product version, references and all trade rows in one coherent view.
                List<Long> fence = jdbc.queryForList("SELECT id FROM catalog_write_lock WHERE id=1 FOR "
                        + (write ? "UPDATE" : "SHARE"), Long.class);
                if (fence.size() != 1) throw unavailable();
                live(current);
                T value = work.apply(current);
                live(current);
                return value;
            });
            if (result == null) throw unavailable();
            return result;
        } catch (DuplicateKeyException failure) {
            if (duplicate == null) throw unavailable();
            throw new AuthFailure(409, duplicate, "This barcode is already allocated, including inactive allocations.");
        } catch (DataAccessException | TransactionException failure) {
            throw unavailable();
        }
    }

    private SellingDetails details(AuthPrincipal actor, ProductRow row) {
        return new SellingDetails(row.product(), Long.toString(row.unitId()), row.product().version(), "INR",
                currentPrice(actor.shopId(), row.unitId()));
    }
    private PriceSnapshot currentPrice(long shopId, long unitId) {
        List<PriceSnapshot> rows = jdbc.query("SELECT " + PRICE_COLUMNS + " FROM product_prices "
                        + "WHERE shop_id=? AND product_unit_id=? ORDER BY id DESC LIMIT 1", PRICE_MAPPER, shopId, unitId);
        return rows.isEmpty() ? null : rows.getFirst();
    }
    private ProductRow visibleProduct(AuthPrincipal actor, long id) {
        ProductRow product = requireProduct(id);
        if (cashier(actor) && (!product.product().active() || !product.referencesActive())) throw notFound();
        return product;
    }
    private ProductRow editableProduct(long id, long expected, boolean active) {
        ProductRow row = requireProduct(id);
        long actual = Long.parseLong(row.product().version());
        if (actual != expected) throw versionConflict();
        if (active && !row.product().active()) throw new AuthFailure(409, "RESOURCE_INACTIVE", "This product is inactive and cannot accept new prices or barcodes.");
        if (active && !row.referencesActive()) throw new AuthFailure(400, "INVALID_REFERENCE", "The product requires active catalogue references.");
        return row;
    }
    private ProductRow requireProduct(long id) {
        List<ProductRow> rows = jdbc.query(PRODUCT_SQL, (rs, row) -> {
            Product value = new Product(rs.getString("id"), rs.getString("sku"), rs.getString("name"),
                    rs.getString("category_id"), rs.getString("category_name"), rs.getString("brand_id"),
                    rs.getString("brand_name"), rs.getString("base_unit_id"), rs.getString("base_unit_code"),
                    rs.getString("base_unit_name"), rs.getBoolean("fractional"), rs.getString("tax_rate_id"),
                    rs.getString("tax_rate_code"), amount(rs, "tax_rate"), rs.getString("hsn"),
                    rs.getInt("warranty_months"), rs.getBoolean("active"), rs.getString("version"));
            long unit = rs.getLong("product_unit_id");
            BigDecimal factor = rs.getBigDecimal("factor");
            if (unit <= 0 || factor == null || factor.compareTo(BigDecimal.ONE) != 0) throw unavailable();
            return new ProductRow(value, unit, rs.getBoolean("references_active"));
        }, id);
        if (rows.isEmpty()) throw notFound();
        if (rows.size() != 1) throw unavailable();
        return rows.getFirst();
    }
    private BarcodeRecord requireBarcode(long productUnitId, long barcodeId) {
        List<BarcodeRecord> rows = jdbc.query("SELECT " + BARCODE_COLUMNS + " FROM product_barcodes WHERE id=? AND product_unit_id=?",
                BARCODE_MAPPER, barcodeId, productUnitId);
        if (rows.size() != 1) throw notFound();
        return rows.getFirst();
    }
    private long bump(AuthPrincipal actor, ProductRow product) {
        if (Long.parseLong(product.product().version()) == Long.MAX_VALUE) throw versionConflict();
        int changed = jdbc.update("UPDATE products SET version=version+1,updated_at=?,updated_by=? WHERE id=? AND version=?",
                now(), actor.userId(), Long.parseLong(product.product().id()), Long.parseLong(product.product().version()));
        if (changed != 1) throw unavailable();
        return Long.parseLong(product.product().version()) + 1;
    }
    private void audit(AuthPrincipal actor, ProductRow product, String action, Object before, Object after,
                       long version, String reason, String correlation) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("productUnitId", Long.toString(product.unitId()));
        details.put("before", before); details.put("after", after); details.put("version", Long.toString(version));
        if (reason != null) details.put("reason", reason);
        String correlationId = correlation != null && correlation.matches("[A-Za-z0-9-]{1,100}")
                ? correlation : UUID.randomUUID().toString();
        jdbc.update("INSERT INTO audit_logs (shop_id,actor_id,action,outcome,entity_type,entity_id,correlation_id,"
                        + "session_family_id,details,occurred_at) VALUES (?,?,?,'SUCCESS','PRODUCTS',?,?,?,?,?)",
                actor.shopId(), actor.userId(), action, Long.parseLong(product.product().id()), correlationId,
                actor.sessionId(), json.writeValueAsString(details), now());
    }
    private long insert(String sql, Object... values) {
        GeneratedKeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < values.length; i++) statement.setObject(i + 1, values[i]);
            return statement;
        }, keys);
        Number key = keys.getKey();
        if (key == null || key.longValue() <= 0) throw unavailable();
        return key.longValue();
    }
    private long count(String sql, Object... values) {
        Long value = jdbc.queryForObject(sql, Long.class, values);
        if (value == null || value < 0 || value > MAX_SAFE_INTEGER) throw unavailable();
        return value;
    }
    private void live(AuthPrincipal actor) {
        if (!clock.instant().isBefore(actor.sessionExpiresAt())) throw AuthFailure.unauthenticated();
    }
    private Timestamp now() { return Timestamp.from(clock.instant()); }
    private static boolean cashier(AuthPrincipal actor) { return "CASHIER".equals(actor.role()); }
    private static String amount(ResultSet row, String column) throws SQLException {
        BigDecimal amount = row.getBigDecimal(column);
        return amount == null ? null : amount.setScale(4).toPlainString();
    }
    private static AuthFailure forbidden() { return new AuthFailure(403, "FORBIDDEN", "You do not have permission for this operation."); }
    private static AuthFailure versionConflict() { return new AuthFailure(409, "VERSION_CONFLICT", "The product has changed. Reload before trying again."); }
    private static AuthFailure notFound() { return new AuthFailure(404, "NOT_FOUND", "The selling configuration record was not found."); }
    private static AuthFailure unavailable() { return new AuthFailure(503, "TRADE_STORE_UNAVAILABLE", "Selling configuration is temporarily unavailable."); }

    private static final RowMapper<PriceSnapshot> PRICE_MAPPER = (rs, row) -> new PriceSnapshot(rs.getString("id"),
            rs.getString("product_version"), amount(rs, "retail_amount"), amount(rs, "wholesale_amount"),
            TaxBasis.valueOf(rs.getString("tax_basis")), rs.getTimestamp("created_at").toInstant());
    private static final RowMapper<BarcodeRecord> BARCODE_MAPPER = (rs, row) -> new BarcodeRecord(rs.getString("id"),
            rs.getString("barcode"), rs.getBoolean("generated"), rs.getBoolean("active"),
            rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("deactivated_at") == null
                    ? null : rs.getTimestamp("deactivated_at").toInstant());
    private record ProductRow(Product product, long unitId, boolean referencesActive) { }
    private record BarcodeLocator(long id, long productId) { }
}
