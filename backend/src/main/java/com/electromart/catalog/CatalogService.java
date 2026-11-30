package com.electromart.catalog;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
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
import com.electromart.catalog.CatalogModels.*;

/** Single-shop catalogue metadata. No opening stock, purchase cost or sales pricing writes. */
@Service
public class CatalogService {
    private static final long MAX_SAFE_INTEGER = 9_007_199_254_740_991L;
    private static final String PRODUCT_COLUMNS = "p.id,p.sku,p.name,p.category_id,c.name AS category_name,"
            + "p.brand_id,b.name AS brand_name,p.base_unit_id,u.code AS base_unit_code,u.name AS base_unit_name,"
            + "u.fractional,p.tax_rate_id,t.code AS tax_rate_code,t.rate AS tax_rate,p.hsn,p.warranty_months,p.active,p.version";
    private static final String PRODUCT_FROM = " FROM products p JOIN categories c ON c.id=p.category_id "
            + "LEFT JOIN brands b ON b.id=p.brand_id JOIN units u ON u.id=p.base_unit_id "
            + "JOIN tax_rates t ON t.id=p.tax_rate_id";
    private static final String ACTIVE_PRODUCT = "p.active=TRUE AND c.active=TRUE AND u.active=TRUE "
            + "AND t.active=TRUE AND (b.id IS NULL OR b.active=TRUE)";
    private final JdbcTemplate jdbc;
    private final AuthOperations auth;
    private final ObjectMapper json;
    private final Clock clock;
    private final TransactionTemplate transaction;

    public CatalogService(JdbcTemplate jdbc, AuthOperations auth, ObjectMapper json, Clock clock,
                          PlatformTransactionManager manager) {
        this.jdbc = jdbc; this.auth = auth; this.json = json; this.clock = clock;
        transaction = new TransactionTemplate(manager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        transaction.setTimeout(15);
    }

    public Page<Versioned> listMasters(AuthPrincipal principal, Kind kind, Query query) {
        return read(principal, kind.permission(false), current -> {
            Boolean active = activeFilter(current, query.active());
            StringBuilder where = new StringBuilder(" WHERE 1=1");
            List<Object> args = new ArrayList<>();
            if (active != null) { where.append(" AND active=?"); args.add(active); }
            if (!query.search().isEmpty()) {
                where.append(kind == Kind.UNIT ? " AND (name LIKE ? ESCAPE '!' OR code LIKE ? ESCAPE '!')"
                        : " AND " + (kind == Kind.TAX_RATE ? "code" : "name") + " LIKE ? ESCAPE '!'");
                args.add(CatalogValidation.like(query.search()));
                if (kind == Kind.UNIT) args.add(CatalogValidation.like(query.search()));
            }
            long count = count("SELECT COUNT(*) FROM " + kind.table + where, args.toArray());
            String order = order(query, kind.sorts, "");
            args.add(query.size()); args.add((long) query.page() * query.size());
            List<Versioned> values = jdbc.query(masterSelect(kind) + where + order + " LIMIT ? OFFSET ?",
                    masterMapper(kind), args.toArray()).stream().map(row -> row.view(kind)).toList();
            return new Page<>(values, query.page(), query.size(), count);
        });
    }

    public Versioned getMaster(AuthPrincipal principal, Kind kind, long id) {
        return read(principal, kind.permission(false), current -> {
            MasterRow row = requireMaster(kind, id);
            if (cashier(current) && !row.active()) throw notFound();
            return row.view(kind);
        });
    }

    public Versioned createName(AuthPrincipal principal, Kind kind, NameInput input, String correlation) {
        if (kind != Kind.CATEGORY && kind != Kind.BRAND) throw CatalogValidation.invalid();
        return write(principal, kind.permission(true), "DUPLICATE_NAME", current -> {
            long id = insert("INSERT INTO " + kind.table + " (name,active,version,created_at,updated_at,created_by,updated_by) "
                            + "VALUES (?,TRUE,0,?,?,?,?)", input.name(), now(), now(), current.userId(), current.userId());
            Versioned after = requireMaster(kind, id).view(kind);
            audit(current, kind.table, id, "CATALOG_CREATE", null, after, correlation);
            return after;
        });
    }
    public Versioned updateName(AuthPrincipal principal, Kind kind, long id, long expected,
                                NameInput input, String correlation) {
        if (kind != Kind.CATEGORY && kind != Kind.BRAND) throw CatalogValidation.invalid();
        return write(principal, kind.permission(true), "DUPLICATE_NAME", current -> {
            MasterRow before = editableMaster(kind, id, expected);
            jdbc.update("UPDATE " + kind.table + " SET name=?,version=version+1,updated_at=?,updated_by=? WHERE id=?",
                    input.name(), now(), current.userId(), id);
            Versioned after = requireMaster(kind, id).view(kind);
            audit(current, kind.table, id, "CATALOG_UPDATE", before.view(kind), after, correlation);
            return after;
        });
    }

    public Versioned createUnit(AuthPrincipal principal, UnitInput input, String correlation) {
        return write(principal, Kind.UNIT.permission(true), "DUPLICATE_CODE", current -> {
            long id = insert("INSERT INTO units (code,name,fractional,active,version,created_at,updated_at,created_by,updated_by) "
                            + "VALUES (?,?,?,TRUE,0,?,?,?,?)", input.code(), input.name(), input.fractional(),
                    now(), now(), current.userId(), current.userId());
            Versioned after = requireMaster(Kind.UNIT, id).view(Kind.UNIT);
            audit(current, "units", id, "CATALOG_CREATE", null, after, correlation);
            return after;
        });
    }
    public Versioned updateUnit(AuthPrincipal principal, long id, long expected, UnitInput input, String correlation) {
        return write(principal, Kind.UNIT.permission(true), "DUPLICATE_CODE", current -> {
            MasterRow before = editableMaster(Kind.UNIT, id, expected);
            if ((!before.code().equals(input.code()) || before.fractional() != input.fractional())
                    && referencedUnit(id)) throw referenced();
            jdbc.update("UPDATE units SET code=?,name=?,fractional=?,version=version+1,updated_at=?,updated_by=? WHERE id=?",
                    input.code(), input.name(), input.fractional(), now(), current.userId(), id);
            Versioned after = requireMaster(Kind.UNIT, id).view(Kind.UNIT);
            audit(current, "units", id, "CATALOG_UPDATE", before.view(Kind.UNIT), after, correlation);
            return after;
        });
    }
    public Versioned createTax(AuthPrincipal principal, TaxRateInput input, String correlation) {
        return write(principal, Kind.TAX_RATE.permission(true), "DUPLICATE_CODE", current -> {
            long id = insert("INSERT INTO tax_rates (code,rate,effective_from,effective_to,active,version,created_at,updated_at,created_by,updated_by) "
                            + "VALUES (?,?,?,?,TRUE,0,?,?,?,?)", input.code(), input.rate(), input.effectiveFrom(), input.effectiveTo(),
                    now(), now(), current.userId(), current.userId());
            Versioned after = requireMaster(Kind.TAX_RATE, id).view(Kind.TAX_RATE);
            audit(current, "tax_rates", id, "CATALOG_CREATE", null, after, correlation);
            return after;
        });
    }
    public Versioned updateTax(AuthPrincipal principal, long id, long expected, TaxRateInput input, String correlation) {
        return write(principal, Kind.TAX_RATE.permission(true), "DUPLICATE_CODE", current -> {
            MasterRow before = editableMaster(Kind.TAX_RATE, id, expected);
            boolean changed = !before.code().equals(input.code()) || before.rate().compareTo(input.rate()) != 0
                    || !before.from().equals(input.effectiveFrom()) || !Objects.equals(before.to(), input.effectiveTo());
            if (changed && count("SELECT COUNT(*) FROM products WHERE tax_rate_id=?", id) > 0) throw referenced();
            jdbc.update("UPDATE tax_rates SET code=?,rate=?,effective_from=?,effective_to=?,version=version+1,"
                            + "updated_at=?,updated_by=? WHERE id=?", input.code(), input.rate(), input.effectiveFrom(),
                    input.effectiveTo(), now(), current.userId(), id);
            Versioned after = requireMaster(Kind.TAX_RATE, id).view(Kind.TAX_RATE);
            audit(current, "tax_rates", id, "CATALOG_UPDATE", before.view(Kind.TAX_RATE), after, correlation);
            return after;
        });
    }

    public Versioned deactivateMaster(AuthPrincipal principal, Kind kind, long id, long expected, String correlation) {
        return write(principal, kind.permission(true), "DUPLICATE_CODE", current -> {
            MasterRow before = requireMaster(kind, id);
            version(before.version(), expected);
            if (!before.active()) return before.view(kind);
            String column = switch (kind) {
                case CATEGORY -> "category_id";
                case BRAND -> "brand_id";
                case UNIT -> "base_unit_id";
                case TAX_RATE -> "tax_rate_id";
            };
            long dependents = kind == Kind.UNIT
                    ? count("SELECT COUNT(*) FROM product_units pu JOIN products p ON p.id=pu.product_id WHERE pu.unit_id=? AND p.active=TRUE", id)
                    : count("SELECT COUNT(*) FROM products WHERE " + column + "=? AND active=TRUE", id);
            if (dependents > 0) throw referenced();
            jdbc.update("UPDATE " + kind.table + " SET active=FALSE,version=version+1,updated_at=?,updated_by=? WHERE id=?",
                    now(), current.userId(), id);
            Versioned after = requireMaster(kind, id).view(kind);
            audit(current, kind.table, id, "CATALOG_DEACTIVATE", before.view(kind), after, correlation);
            return after;
        });
    }

    public Page<Product> listProducts(AuthPrincipal principal, Query query) {
        return read(principal, "products:read", current -> {
            Boolean active = activeFilter(current, query.active());
            StringBuilder where = new StringBuilder(" WHERE 1=1");
            List<Object> args = new ArrayList<>();
            if (cashier(current)) where.append(" AND ").append(ACTIVE_PRODUCT);
            else if (active != null) { where.append(" AND p.active=?"); args.add(active); }
            if (!query.search().isEmpty()) {
                where.append(" AND (p.name LIKE ? ESCAPE '!' OR p.sku LIKE ? ESCAPE '!')");
                args.add(CatalogValidation.like(query.search())); args.add(CatalogValidation.like(query.search()));
            }
            long count = count("SELECT COUNT(*)" + PRODUCT_FROM + where, args.toArray());
            String order = order(query, Set.of("id", "sku", "name"), "p.");
            args.add(query.size()); args.add((long) query.page() * query.size());
            List<Product> items = jdbc.query("SELECT " + PRODUCT_COLUMNS + PRODUCT_FROM + where + order + " LIMIT ? OFFSET ?",
                    PRODUCT_MAPPER, args.toArray());
            return new Page<>(items, query.page(), query.size(), count);
        });
    }
    public Product getProduct(AuthPrincipal principal, long id) {
        return read(principal, "products:read", current -> product(id, cashier(current)));
    }
    public Product createProduct(AuthPrincipal principal, ProductInput input, String correlation) {
        return write(principal, "products:write", "DUPLICATE_SKU", current -> {
            references(input, null);
            long id = insert("INSERT INTO products (sku,name,category_id,brand_id,base_unit_id,tax_rate_id,hsn,warranty_months,"
                            + "active,version,created_at,updated_at,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?,TRUE,0,?,?,?,?)",
                    input.sku(), input.name(), input.categoryId(), input.brandId(), input.baseUnitId(), input.taxRateId(),
                    input.hsn(), input.warrantyMonths(), now(), now(), current.userId(), current.userId());
            // The only conversion this milestone creates: a product's immutable base unit.
            insert("INSERT INTO product_units (product_id,unit_id,factor) VALUES (?,?,?)",
                    id, input.baseUnitId(), new BigDecimal("1.000000"));
            Product after = product(id, false);
            audit(current, "products", id, "CATALOG_CREATE", null, after, correlation);
            return after;
        });
    }
    public Product updateProduct(AuthPrincipal principal, long id, long expected, ProductInput input, String correlation) {
        return write(principal, "products:write", "DUPLICATE_SKU", current -> {
            Product before = product(id, false);
            version(Long.parseLong(before.version()), expected);
            if (!before.active()) throw inactive();
            if (input.baseUnitId() != Long.parseLong(before.baseUnitId())) {
                throw new AuthFailure(409, "BASE_UNIT_IMMUTABLE", "The base unit of an existing product cannot be changed.");
            }
            references(input, before);
            jdbc.update("UPDATE products SET sku=?,name=?,category_id=?,brand_id=?,tax_rate_id=?,hsn=?,warranty_months=?,"
                            + "version=version+1,updated_at=?,updated_by=? WHERE id=?", input.sku(), input.name(),
                    input.categoryId(), input.brandId(), input.taxRateId(), input.hsn(), input.warrantyMonths(), now(), current.userId(), id);
            Product after = product(id, false);
            audit(current, "products", id, "CATALOG_UPDATE", before, after, correlation);
            return after;
        });
    }
    public Product deactivateProduct(AuthPrincipal principal, long id, long expected, String correlation) {
        return write(principal, "products:write", "DUPLICATE_SKU", current -> {
            Product before = product(id, false);
            version(Long.parseLong(before.version()), expected);
            if (!before.active()) return before;
            jdbc.update("UPDATE products SET active=FALSE,version=version+1,updated_at=?,updated_by=? WHERE id=?",
                    now(), current.userId(), id);
            Product after = product(id, false);
            audit(current, "products", id, "CATALOG_DEACTIVATE", before, after, correlation);
            return after;
        });
    }

    private void references(ProductInput input, Product before) {
        reference(Kind.CATEGORY, input.categoryId(), before == null ? null : before.categoryId());
        if (input.brandId() != null) reference(Kind.BRAND, input.brandId(), before == null ? null : before.brandId());
        reference(Kind.UNIT, input.baseUnitId(), before == null ? null : before.baseUnitId());
        reference(Kind.TAX_RATE, input.taxRateId(), before == null ? null : before.taxRateId());
    }
    private void reference(Kind kind, long id, String unchanged) {
        List<MasterRow> found = jdbc.query(masterSelect(kind) + " WHERE id=?", masterMapper(kind), id);
        if (found.isEmpty() || (!found.getFirst().active() && !Long.toString(id).equals(unchanged))) {
            throw new AuthFailure(400, "INVALID_REFERENCE", "Choose an available catalogue reference.");
        }
    }
    private boolean referencedUnit(long id) { return count("SELECT COUNT(*) FROM product_units WHERE unit_id=?", id) > 0; }
    private MasterRow editableMaster(Kind kind, long id, long expected) {
        MasterRow row = requireMaster(kind, id);
        version(row.version(), expected);
        if (!row.active()) throw inactive();
        return row;
    }
    private MasterRow requireMaster(Kind kind, long id) {
        if (id <= 0) throw CatalogValidation.invalid();
        List<MasterRow> found = jdbc.query(masterSelect(kind) + " WHERE id=?", masterMapper(kind), id);
        if (found.isEmpty()) throw notFound();
        return found.getFirst();
    }
    private Product product(long id, boolean activeOnly) {
        if (id <= 0) throw CatalogValidation.invalid();
        List<Product> found = jdbc.query("SELECT " + PRODUCT_COLUMNS + PRODUCT_FROM + " WHERE p.id=?"
                + (activeOnly ? " AND " + ACTIVE_PRODUCT : ""), PRODUCT_MAPPER, id);
        if (found.isEmpty()) throw notFound();
        return found.getFirst();
    }
    private <T> T read(AuthPrincipal principal, String permission, Function<AuthPrincipal, T> work) {
        return run(null, () -> work.apply(authorize(principal, permission)));
    }
    private <T> T write(AuthPrincipal principal, String permission, String duplicate, Function<AuthPrincipal, T> work) {
        return run(duplicate, () -> {
            AuthPrincipal current = authorize(principal, permission);
            if (!Set.of("ADMIN", "MANAGER").contains(current.role())) throw forbidden();
            // Dedicated constant-row fence: runtime has UPDATE on this sole-column table.
            // The id=1 constraint prevents changing its value; shops retain SELECT only.
            List<Long> fence = jdbc.queryForList("SELECT id FROM catalog_write_lock WHERE id=1 FOR UPDATE", Long.class);
            if (fence.size() != 1) throw unavailable();
            requireLiveSession(current);
            T result = work.apply(current);
            // Locks protect database state; time can still advance while work waits/runs.
            // Expiry before commit rolls back both the mutation and its audit.
            requireLiveSession(current);
            return result;
        });
    }
    private void requireLiveSession(AuthPrincipal principal) {
        if (!clock.instant().isBefore(principal.sessionExpiresAt())) throw AuthFailure.unauthenticated();
    }
    private AuthPrincipal authorize(AuthPrincipal principal, String permission) {
        if (principal == null) throw AuthFailure.unauthenticated();
        // REQUIRED propagation joins the outer catalogue transaction. User -> session
        // shared locks stay held until both mutation and its audit commit together.
        AuthPrincipal current = auth.authenticate(principal.userId(), principal.sessionId(),
                principal.shopId(), principal.securityVersion());
        if (current.mustChangePassword()) throw new AuthFailure(403, "PASSWORD_CHANGE_REQUIRED", "Change your password before continuing.");
        if (!current.permissions().contains(permission)) throw forbidden();
        return current;
    }
    private <T> T run(String duplicate, java.util.function.Supplier<T> work) {
        try {
            T result = transaction.execute(status -> work.get());
            if (result == null) throw unavailable();
            return result;
        } catch (DuplicateKeyException failure) {
            if (duplicate == null) throw unavailable();
            throw new AuthFailure(409, duplicate, "A catalogue record already uses this unique value.");
        } catch (DataAccessException | TransactionException failure) { throw unavailable(); }
    }
    private void audit(AuthPrincipal principal, String table, long id, String action, Versioned before,
                       Versioned after, String correlation) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("before", before); details.put("after", after); details.put("version", after.version());
        String correlationId = correlation != null && correlation.matches("[A-Za-z0-9-]{1,100}")
                ? correlation : UUID.randomUUID().toString();
        jdbc.update("INSERT INTO audit_logs (shop_id,actor_id,action,outcome,entity_type,entity_id,correlation_id,"
                        + "session_family_id,details,occurred_at) VALUES (?,?,?,'SUCCESS',?,?,?,?,?,?)",
                principal.shopId(), principal.userId(), action, table.toUpperCase(Locale.ROOT), id,
                correlationId, principal.sessionId(), json.writeValueAsString(details), now());
    }
    private long insert(String sql, Object... values) {
        GeneratedKeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < values.length; i++) statement.setObject(i + 1, values[i]);
            return statement;
        }, keys);
        Number key = keys.getKey();
        if (key == null) throw unavailable();
        return key.longValue();
    }
    private long count(String sql, Object... values) {
        Long count = jdbc.queryForObject(sql, Long.class, values);
        if (count == null || count < 0 || count > MAX_SAFE_INTEGER) throw unavailable();
        return count;
    }
    private Timestamp now() { return Timestamp.from(clock.instant()); }
    private static Boolean activeFilter(AuthPrincipal principal, Boolean requested) {
        if (cashier(principal)) {
            if (Boolean.FALSE.equals(requested)) throw forbidden();
            return true;
        }
        return requested;
    }
    private static boolean cashier(AuthPrincipal principal) { return "CASHIER".equals(principal.role()); }
    private static void version(long actual, long expected) {
        if (actual != expected || actual == Long.MAX_VALUE) {
            throw new AuthFailure(409, "VERSION_CONFLICT", "This record changed. Reload it before saving.");
        }
    }
    private static String order(Query query, Set<String> allowed, String prefix) {
        if (!allowed.contains(query.sort())) throw CatalogValidation.invalid();
        String direction = query.ascending() ? " ASC" : " DESC";
        return " ORDER BY " + prefix + query.sort() + direction
                + ("id".equals(query.sort()) ? "" : "," + prefix + "id" + direction);
    }
    private static String masterSelect(Kind kind) {
        return "SELECT id,active,version," + switch (kind) {
            case CATEGORY, BRAND -> "name";
            case UNIT -> "code,name,fractional";
            case TAX_RATE -> "code,rate,effective_from,effective_to";
        } + " FROM " + kind.table;
    }
    private static RowMapper<MasterRow> masterMapper(Kind kind) {
        return (rs, n) -> new MasterRow(rs.getLong("id"), kind == Kind.TAX_RATE ? null : rs.getString("name"),
                kind == Kind.UNIT || kind == Kind.TAX_RATE ? rs.getString("code") : null,
                kind == Kind.UNIT && rs.getBoolean("fractional"), kind == Kind.TAX_RATE ? rs.getBigDecimal("rate") : null,
                kind == Kind.TAX_RATE ? date(rs, "effective_from") : null,
                kind == Kind.TAX_RATE ? date(rs, "effective_to") : null, rs.getBoolean("active"), rs.getLong("version"));
    }
    private static LocalDate date(ResultSet rs, String name) throws SQLException {
        java.sql.Date value = rs.getDate(name);
        return value == null ? null : value.toLocalDate();
    }
    private record MasterRow(long id, String name, String code, boolean fractional, BigDecimal rate,
                             LocalDate from, LocalDate to, boolean active, long version) {
        Versioned view(Kind kind) {
            String identity = Long.toString(id), generation = Long.toString(version);
            return switch (kind) {
                case CATEGORY -> new Category(identity, name, active, generation);
                case BRAND -> new Brand(identity, name, active, generation);
                case UNIT -> new Unit(identity, code, name, fractional, active, generation);
                case TAX_RATE -> new TaxRate(identity, code, rate.setScale(4).toPlainString(), from, to, active, generation);
            };
        }
    }
    private static final RowMapper<Product> PRODUCT_MAPPER = (rs, n) -> new Product(
            Long.toString(rs.getLong("id")), rs.getString("sku"), rs.getString("name"),
            Long.toString(rs.getLong("category_id")), rs.getString("category_name"),
            rs.getObject("brand_id") == null ? null : Long.toString(rs.getLong("brand_id")), rs.getString("brand_name"),
            Long.toString(rs.getLong("base_unit_id")), rs.getString("base_unit_code"), rs.getString("base_unit_name"),
            rs.getBoolean("fractional"), Long.toString(rs.getLong("tax_rate_id")), rs.getString("tax_rate_code"),
            rs.getBigDecimal("tax_rate").setScale(4).toPlainString(), rs.getString("hsn"), rs.getInt("warranty_months"),
            rs.getBoolean("active"), Long.toString(rs.getLong("version")));
    private static AuthFailure forbidden() { return new AuthFailure(403, "FORBIDDEN", "This catalogue operation is not permitted."); }
    private static AuthFailure notFound() { return new AuthFailure(404, "NOT_FOUND", "The catalogue record was not found."); }
    private static AuthFailure inactive() { return new AuthFailure(409, "RESOURCE_INACTIVE", "Inactive records cannot be edited."); }
    private static AuthFailure referenced() { return new AuthFailure(409, "REFERENCED_RECORD", "This record is referenced by products and cannot be changed in that way."); }
    private static AuthFailure unavailable() { return new AuthFailure(503, "CATALOG_STORE_UNAVAILABLE", "The catalogue is temporarily unavailable."); }
}
