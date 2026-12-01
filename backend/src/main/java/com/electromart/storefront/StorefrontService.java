package com.electromart.storefront;

import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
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
import com.electromart.catalog.CatalogValidation;
import com.electromart.storefront.StorefrontModels.*;

/** Only explicitly published catalog records appear in public projections. */
@Service
public class StorefrontService {
    private static final String VISIBLE =
            "p.active=TRUE AND c.active=TRUE AND u.active=TRUE AND t.active=TRUE "
            + "AND (b.id IS NULL OR b.active=TRUE)";
    private static final String FROM =
            " FROM storefront_listings l JOIN products p ON p.id=l.product_id "
            + "JOIN categories c ON c.id=p.category_id "
            + "LEFT JOIN brands b ON b.id=p.brand_id "
            + "JOIN units u ON u.id=p.base_unit_id JOIN tax_rates t ON t.id=p.tax_rate_id "
            + "JOIN product_units pu ON pu.product_id=p.id AND pu.unit_id=p.base_unit_id AND pu.factor=1.000000 "
            + "LEFT JOIN stock_balances sb ON sb.product_id=p.id AND sb.shop_id=l.shop_id ";
    private static final String HAS_PRICE =
            "EXISTS (SELECT 1 FROM product_prices pp WHERE pp.shop_id=l.shop_id AND pp.product_unit_id=pu.id)";
    private static final String PUBLIC_WHERE =
            " WHERE l.shop_id=? AND l.published=TRUE AND " + VISIBLE + " AND " + HAS_PRICE;
    private static final String PUBLIC_COLUMNS =
            "SELECT l.id AS listing_id,p.id AS product_id,l.slug,p.name,c.id AS category_id,"
            + "c.name AS category_name,b.name AS brand_name,l.short_description,l.description,l.featured,"
            + "(SELECT pp.retail_amount FROM product_prices pp "
            + "WHERE pp.shop_id=l.shop_id AND pp.product_unit_id=pu.id ORDER BY pp.id DESC LIMIT 1) AS retail_amount,"
            + "(SELECT pp.tax_basis FROM product_prices pp "
            + "WHERE pp.shop_id=l.shop_id AND pp.product_unit_id=pu.id ORDER BY pp.id DESC LIMIT 1) AS tax_basis,"
            + "sb.id AS balance_id,sb.quantity AS stock_quantity";
    private static final RowMapper<PublishedRow> PUBLIC_MAPPER = (rs, index) ->
            new PublishedRow(rs.getLong("listing_id"), rs.getString("product_id"),
                    rs.getString("slug"), rs.getString("name"), rs.getString("category_id"),
                    rs.getString("category_name"), rs.getString("brand_name"),
                    rs.getString("short_description"), rs.getString("description"),
                    rs.getBoolean("featured"), rs.getBigDecimal("retail_amount").toPlainString(),
                    rs.getString("tax_basis"), rs.getObject("balance_id") == null ? "UNKNOWN"
                            : rs.getBigDecimal("stock_quantity").signum() > 0 ? "IN_STOCK" : "OUT_OF_STOCK");
    private static final RowMapper<ListingRow> LISTING_MAPPER = (rs, index) ->
            new ListingRow(rs.getLong("id"), rs.getLong("product_id"), rs.getString("slug"),
                    rs.getString("short_description"), rs.getString("description"),
                    rs.getBoolean("featured"), rs.getBoolean("published"), rs.getLong("version"));

    private final JdbcTemplate jdbc;
    private final AuthOperations auth;
    private final ObjectMapper json;
    private final Clock clock;
    private final TransactionTemplate read;
    private final TransactionTemplate write;

    public StorefrontService(JdbcTemplate jdbc, AuthOperations auth, ObjectMapper json,
                             Clock clock, PlatformTransactionManager manager) {
        this.jdbc = jdbc; this.auth = auth; this.json = json; this.clock = clock;
        this.read = new TransactionTemplate(manager);
        read.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        read.setTimeout(15);
        this.write = new TransactionTemplate(manager);
        write.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        write.setTimeout(15);
    }

    public Page<Product> products(Query query) {
        return read(() -> {
            long shop = shop();
            StringBuilder where = new StringBuilder(PUBLIC_WHERE);
            List<Object> filters = new ArrayList<>();
            filters.add(shop);
            if (query.categoryId() != null) {
                where.append(" AND c.id=?");
                filters.add(query.categoryId());
            }
            if (!query.search().isEmpty()) {
                where.append(" AND (p.name LIKE ? ESCAPE '!' OR b.name LIKE ? ESCAPE '!')");
                String pattern = CatalogValidation.like(query.search());
                filters.add(pattern); filters.add(pattern);
            }
            long total = count("SELECT COUNT(*)" + FROM + where, filters.toArray());
            filters.add(query.size());
            filters.add((long) query.page() * query.size());
            List<Product> rows = jdbc.query(PUBLIC_COLUMNS + FROM + where + " ORDER BY l.id DESC LIMIT ? OFFSET ?",
                    PUBLIC_MAPPER, filters.toArray()).stream().map(this::product).toList();
            return new Page<>(rows, query.page(), query.size(), total);
        });
    }

    public Product product(String slug) {
        return read(() -> {
            List<PublishedRow> rows = jdbc.query(PUBLIC_COLUMNS + FROM + PUBLIC_WHERE + " AND l.slug=?",
                    PUBLIC_MAPPER, shop(), slug);
            if (rows.isEmpty()) throw missing();
            return product(rows.getFirst());
        });
    }

    public List<Category> categories() {
        return read(() -> jdbc.query(
                "SELECT c.id,c.name,COUNT(*) AS product_count" + FROM + PUBLIC_WHERE
                        + " GROUP BY c.id,c.name ORDER BY c.name,c.id",
                (rs, index) -> new Category(rs.getString("id"), rs.getString("name"),
                        rs.getLong("product_count")), shop()));
    }

    public ManagementListing management(AuthPrincipal actor, long id) {
        return read(() -> managementRow(requireStaff(actor), listing(id, false)));
    }

    public ManagementListing create(AuthPrincipal actor, ListingInput input, String correlation) {
        return write(() -> {
            AuthPrincipal current = lockStaff(actor);
            requireActiveProduct(input.productId());
            long id = insert("INSERT INTO storefront_listings "
                            + "(shop_id,product_id,slug,short_description,description,featured,published,version,"
                            + "created_at,updated_at,created_by,updated_by) "
                            + "VALUES (?,?,?,?,?,?,FALSE,0,?,?,?,?)",
                    current.shopId(), input.productId(), input.slug(), input.shortDescription(), input.description(),
                    input.featured(), now(), now(), current.userId(), current.userId());
            replaceImages(id, input.images());
            ManagementListing result = managementRow(current, listing(id, false));
            audit(current, id, "STOREFRONT_CREATE", result, correlation);
            validSession(current);
            return result;
        });
    }

    public ManagementListing update(AuthPrincipal actor, long id, long expected,
                                    ListingInput input, String correlation) {
        return write(() -> {
            AuthPrincipal current = lockStaff(actor);
            ListingRow before = listing(id, true);
            if (before.version() != expected || before.version() == Long.MAX_VALUE) {
                throw new AuthFailure(409, "VERSION_CONFLICT", "The listing changed. Reload it before saving.");
            }
            requireActiveProduct(before.productId());
            if (input.published()) {
                if (input.images().isEmpty()) throw StorefrontValidation.invalid();
                requireCurrentPrice(current.shopId(), before.productId());
            }
            jdbc.update("UPDATE storefront_listings SET slug=?,short_description=?,description=?,featured=?,"
                            + "published=?,version=version+1,updated_at=?,updated_by=? WHERE id=? AND shop_id=?",
                    input.slug(), input.shortDescription(), input.description(), input.featured(),
                    input.published(), now(), current.userId(), id, current.shopId());
            replaceImages(id, input.images());
            ManagementListing result = managementRow(current, listing(id, false));
            audit(current, id, "STOREFRONT_UPDATE", result, correlation);
            validSession(current);
            return result;
        });
    }

    private Product product(PublishedRow row) {
        return new Product(row.productId(), row.slug(), row.name(), row.categoryId(),
                row.categoryName(), row.brandName(), row.shortDescription(), row.description(),
                row.featured(), row.retailPrice(), "INR", row.taxBasis(), row.availability(),
                images(row.listingId()));
    }

    private List<Image> images(long listingId) {
        return jdbc.query("SELECT asset_path,alt_text,position FROM product_images "
                        + "WHERE listing_id=? ORDER BY position",
                (rs, index) -> new Image(rs.getString("asset_path"), rs.getString("alt_text"),
                        rs.getInt("position")), listingId);
    }

    private ManagementListing managementRow(AuthPrincipal actor, ListingRow row) {
        if (jdbc.queryForObject("SELECT COUNT(*) FROM storefront_listings WHERE id=? AND shop_id=?",
                Integer.class, row.id(), actor.shopId()) != 1) throw missing();
        return new ManagementListing(Long.toString(row.id()), Long.toString(row.productId()), row.slug(),
                row.shortDescription(), row.description(), row.featured(), row.published(),
                Long.toString(row.version()), images(row.id()));
    }

    private ListingRow listing(long id, boolean locked) {
        List<ListingRow> found = jdbc.query("SELECT id,product_id,slug,short_description,description,"
                        + "featured,published,version FROM storefront_listings WHERE id=? AND shop_id=?"
                        + (locked ? " FOR UPDATE" : ""),
                LISTING_MAPPER, id, shop());
        if (found.isEmpty()) throw missing();
        return found.getFirst();
    }

    private void requireActiveProduct(long id) {
        Long found = jdbc.queryForObject("SELECT COUNT(*) FROM products p "
                        + "JOIN categories c ON c.id=p.category_id LEFT JOIN brands b ON b.id=p.brand_id "
                        + "JOIN units u ON u.id=p.base_unit_id JOIN tax_rates t ON t.id=p.tax_rate_id "
                        + "WHERE p.id=? AND " + VISIBLE, Long.class, id);
        if (found == null || found != 1) throw new AuthFailure(409, "PRODUCT_UNAVAILABLE",
                "The product or one of its catalogue references is inactive or missing.");
    }

    private void requireCurrentPrice(long shopId, long productId) {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM product_prices pp "
                        + "JOIN product_units pu ON pu.id=pp.product_unit_id "
                        + "JOIN products p ON p.id=pu.product_id AND p.base_unit_id=pu.unit_id "
                        + "WHERE pp.shop_id=? AND p.id=? AND pu.factor=1.000000",
                Long.class, shopId, productId);
        if (count == null || count == 0) throw new AuthFailure(409, "PRICE_REQUIRED",
                "Set a current retail price before publishing the product.");
    }

    private AuthPrincipal requireStaff(AuthPrincipal actor) {
        if (actor == null) throw AuthFailure.unauthenticated();
        AuthPrincipal current = auth.authenticate(actor.userId(), actor.sessionId(),
                actor.shopId(), actor.securityVersion());
        if (current.mustChangePassword()) throw new AuthFailure(403, "PASSWORD_CHANGE_REQUIRED",
                "Change the password before managing listings.");
        if (!Set.of("ADMIN", "MANAGER").contains(current.role())
                || !current.permissions().contains("products:write")) {
            throw new AuthFailure(403, "FORBIDDEN", "Listing management is not permitted.");
        }
        validSession(current);
        return current;
    }

    private AuthPrincipal lockStaff(AuthPrincipal actor) {
        AuthPrincipal current = requireStaff(actor);
        List<Long> fence = jdbc.queryForList("SELECT id FROM catalog_write_lock WHERE id=1 FOR UPDATE", Long.class);
        if (fence.size() != 1) throw AuthFailure.unavailable();
        validSession(current);
        return current;
    }

    private void validSession(AuthPrincipal current) {
        if (!clock.instant().isBefore(current.sessionExpiresAt())) throw AuthFailure.unauthenticated();
    }

    private void replaceImages(long id, List<ImageInput> files) {
        jdbc.update("DELETE FROM product_images WHERE listing_id=?", id);
        for (int i = 0; i < files.size(); i++) {
            ImageInput file = files.get(i);
            jdbc.update("INSERT INTO product_images (listing_id,asset_path,alt_text,position,created_at) "
                    + "VALUES (?,?,?,?,?)", id, file.assetPath(), file.altText(), i, now());
        }
    }

    private void audit(AuthPrincipal actor, long id, String action,
                       ManagementListing result, String correlation) {
        String idempotentCorrelation = correlation != null && correlation.matches("[A-Za-z0-9-]{1,100}")
                ? correlation : UUID.randomUUID().toString();
        Map<String, Object> safe = new LinkedHashMap<>();
        safe.put("listingId", result.id());
        safe.put("productId", result.productId());
        safe.put("slug", result.slug());
        safe.put("published", result.published());
        safe.put("version", result.version());
        safe.put("imageCount", result.images().size());
        jdbc.update("INSERT INTO audit_logs (shop_id,actor_id,action,outcome,entity_type,entity_id,"
                        + "correlation_id,session_family_id,details,occurred_at) "
                        + "VALUES (?,?,?,'SUCCESS','STOREFRONT_LISTING',?,?,?,?,?)",
                actor.shopId(), actor.userId(), action, id, idempotentCorrelation,
                actor.sessionId(), json.writeValueAsString(safe), now());
    }

    private long shop() {
        List<Long> shops = jdbc.queryForList("SELECT id FROM shops ORDER BY id LIMIT 2", Long.class);
        if (shops.size() != 1) throw AuthFailure.unavailable();
        return shops.getFirst();
    }

    private long insert(String sql, Object... values) {
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(sql, PreparedStatement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < values.length; i++) statement.setObject(i + 1, values[i]);
            return statement;
        }, key);
        if (key.getKey() == null) throw AuthFailure.unavailable();
        return key.getKey().longValue();
    }

    private long count(String sql, Object... values) {
        Long value = jdbc.queryForObject(sql, Long.class, values);
        if (value == null || value < 0 || value > 9_007_199_254_740_991L) throw AuthFailure.unavailable();
        return value;
    }

    private Timestamp now() { return Timestamp.from(clock.instant()); }

    private <T> T read(Supplier<T> task) { return execute(read, task, false); }
    private <T> T write(Supplier<T> task) { return execute(write, task, true); }
    private <T> T execute(TransactionTemplate tx, Supplier<T> task, boolean mutation) {
        try { return tx.execute(status -> task.get()); }
        catch (DuplicateKeyException conflict) {
            throw new AuthFailure(409, "LISTING_CONFLICT", "A listing already uses this product, slug or image.");
        }
        catch (DataAccessException | TransactionException failure) {
            throw new AuthFailure(503, "STOREFRONT_UNAVAILABLE", "The storefront is temporarily unavailable.");
        }
    }

    private static AuthFailure missing() {
        return new AuthFailure(404, "NOT_FOUND", "The storefront record was not found.");
    }

    private record ListingRow(long id, long productId, String slug, String shortDescription,
                              String description, boolean featured, boolean published, long version) { }
    private record PublishedRow(long listingId, String productId, String slug, String name,
                                String categoryId, String categoryName, String brandName,
                                String shortDescription, String description, boolean featured,
                                String retailPrice, String taxBasis, String availability) { }
}
