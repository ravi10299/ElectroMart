package com.electromart;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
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

/** Real HTTP, Spring Security and disposable MySQL; no production database. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("local")
class StorefrontFlowIT {
    private static final String PASSWORD = "Storefront!Fixture!5Jz#";
    @Autowired Flyway flyway;
    @Autowired PasswordService passwords;
    @Autowired Clock clock;
    @Autowired ObjectMapper json;
    @Value("${local.server.port}") int port;
    private JdbcTemplate db;
    private long product;
    private long unpriced;
    private long adminId;
    private long shopId;

    @DynamicPropertySource static void configure(DynamicPropertyRegistry registry) {
        AuthTestSupport.configure(registry);
    }

    @BeforeEach void prepare() {
        db = new JdbcTemplate(flyway.getConfiguration().getDataSource());
        clean();
        new BootstrapService(flyway, passwords, clock).provision("storefront_admin", PASSWORD,
                "Storefront fixture Admin", "SF", "Storefront shop", "Disposable test fixture");
        adminId = db.queryForObject("SELECT id FROM users WHERE username='storefront_admin'", Long.class);
        shopId = db.queryForObject("SELECT id FROM shops", Long.class);
        db.update("INSERT INTO categories (name) VALUES ('Phones')");
        long category = db.queryForObject("SELECT id FROM categories WHERE name='Phones'", Long.class);
        db.update("INSERT INTO brands (name) VALUES ('Fixture Brand')");
        long brand = db.queryForObject("SELECT id FROM brands WHERE name='Fixture Brand'", Long.class);
        db.update("INSERT INTO tax_rates (code,rate,effective_from) VALUES ('GST_F','18.0000','2026-01-01')");
        long tax = db.queryForObject("SELECT id FROM tax_rates WHERE code='GST_F'", Long.class);
        long unit = db.queryForObject("SELECT id FROM units WHERE code='PCS'", Long.class);
        db.update("INSERT INTO products (sku,name,category_id,brand_id,base_unit_id,tax_rate_id) "
                + "VALUES ('PHONE_A','Fixture Phone',?,?,?,?)", category, brand, unit, tax);
        db.update("INSERT INTO products (sku,name,category_id,brand_id,base_unit_id,tax_rate_id) "
                + "VALUES ('PHONE_B','Unpriced Phone',?,?,?,?)", category, brand, unit, tax);
        product = db.queryForObject("SELECT id FROM products WHERE sku='PHONE_A'", Long.class);
        unpriced = db.queryForObject("SELECT id FROM products WHERE sku='PHONE_B'", Long.class);
        db.update("INSERT INTO product_units (product_id,unit_id,factor) VALUES (?,?,1.000000)",
                product, unit);
        db.update("INSERT INTO product_units (product_id,unit_id,factor) VALUES (?,?,1.000000)",
                unpriced, unit);
        long productUnit = db.queryForObject("SELECT id FROM product_units WHERE product_id=?",
                Long.class, product);
        db.update("INSERT INTO product_prices "
                        + "(shop_id,product_unit_id,product_version,retail_amount,wholesale_amount,"
                        + "tax_basis,reason,created_at,created_by) "
                        + "VALUES (?,?,0,1999.0000,1700.0000,'INCLUSIVE','Fixture setup',UTC_TIMESTAMP(6),?)",
                shopId, productUnit, adminId);
        db.update("INSERT INTO stock_balances (shop_id,product_id,quantity) VALUES (?,?,3.000000)",
                shopId, product);
    }

    @AfterEach void cleanup() { clean(); }

    private void clean() {
        if (db == null) return;
        db.update("DELETE FROM product_images");
        db.update("DELETE FROM storefront_listings");
        db.update("DELETE FROM suppliers");
        db.update("DELETE FROM stock_movements");
        db.update("DELETE FROM stock_adjustments");
        db.update("DELETE FROM stock_balances");
        db.update("DELETE FROM product_barcodes");
        db.update("DELETE FROM product_prices");
        db.update("DELETE FROM product_units");
        db.update("DELETE FROM products");
        db.update("DELETE FROM categories");
        db.update("DELETE FROM brands");
        db.update("DELETE FROM tax_rates");
        db.update("DELETE FROM units WHERE code NOT IN ('PCS','MTR','BOX')");
        db.update("UPDATE units SET created_by=NULL,updated_by=NULL,active=TRUE,version=0 "
                + "WHERE code IN ('PCS','MTR','BOX')");
        db.update("DELETE FROM audit_logs");
        db.update("UPDATE refresh_tokens SET consumed_at=NULL,replaced_by_id=NULL");
        db.update("DELETE FROM refresh_tokens");
        db.update("DELETE FROM auth_sessions");
        db.update("DELETE FROM user_roles");
        db.update("UPDATE shops SET created_by=NULL,updated_by=NULL");
        db.update("UPDATE users SET created_by=NULL,updated_by=NULL");
        db.update("DELETE FROM shops");
        db.update("DELETE FROM users");
    }

    @Test void onlyPublishedProductsAppearAndInternalPricesRemainPrivate() throws Exception {
        String admin = login("storefront_admin");
        String id = id(request("POST", "/storefront/manage/listings",
                create(product, "fixture-phone"), admin, null));
        assertThat(data(request("GET", "/storefront/products", null, null, null))
                .path("totalElements").asInt()).isZero();
        var publication = request("PUT", "/storefront/manage/listings/" + id,
                update("fixture-phone", true), admin, "\"0\"");
        assertStatus(publication, 200);
        assertThat(data(publication).path("published").asBoolean()).isTrue();
        assertThat(publication.headers().firstValue("ETag")).contains("\"1\"");

        var result = request("GET", "/storefront/products?q=Fixture&size=10", null, null, null);
        assertStatus(result, 200);
        JsonNode listing = data(result).path("items").get(0);
        assertThat(data(result).path("totalElements").asInt()).isEqualTo(1);
        assertThat(listing.path("id").asString()).isEqualTo(Long.toString(product));
        assertThat(listing.path("retailPrice").asString()).isEqualTo("1999.0000");
        assertThat(listing.path("currency").asString()).isEqualTo("INR");
        assertThat(listing.path("taxBasis").asString()).isEqualTo("INCLUSIVE");
        assertThat(listing.path("availability").asString()).isEqualTo("IN_STOCK");
        assertThat(listing.path("images").get(0).path("assetPath").asString())
                .isEqualTo("/product-images/fixture-phone/front.webp");
        assertThat(listing.propertyNames()).doesNotContain(
                "wholesalePrice", "cost", "stockQuantity", "actorId", "audit", "shopId");
        assertStatus(request("GET", "/storefront/products/fixture-phone", null, null, null), 200);
        assertThat(data(request("GET", "/storefront/categories", null, null, null)).size()).isEqualTo(1);

        db.update("UPDATE products SET active=FALSE WHERE id=?", product);
        assertThat(data(request("GET", "/storefront/products", null, null, null))
                .path("totalElements").asLong()).isZero();
        assertStatus(request("GET", "/storefront/products/fixture-phone", null, null, null), 404);
    }

    @Test void authorizationAndOptimisticConcurrencyPreventUnauthorizedChanges() throws Exception {
        String admin = login("storefront_admin");
        String id = id(request("POST", "/storefront/manage/listings", create(product, "secured-phone"), admin, null));
        db.update("INSERT INTO users(username,password_hash,display_name) VALUES (?,?,?)",
                "storefront_cashier", passwords.encode(PASSWORD), "Fixture cashier");
        db.update("INSERT INTO user_roles(user_id,role_id) SELECT u.id,r.id FROM users u CROSS JOIN roles r "
                + "WHERE u.username='storefront_cashier' AND r.code='CASHIER'");
        String cashier = login("storefront_cashier");
        assertStatus(request("PUT", "/storefront/manage/listings/" + id,
                update("secured-phone", true), cashier, "\"0\""), 403);
        int missingAuth = request("PUT", "/storefront/manage/listings/" + id,
                update("secured-phone", true), null, "\"0\"").statusCode();
        assertThat(missingAuth).isIn(401, 403);
        assertStatus(request("PUT", "/storefront/manage/listings/" + id,
                update("secured-phone", true), admin, "\"0\""), 200);
        assertCode(request("PUT", "/storefront/manage/listings/" + id,
                update("replayed-phone", true), admin, "\"0\""), 409, "VERSION_CONFLICT");
        assertThat(data(request("GET", "/storefront/manage/listings/" + id, null, admin, null))
                .path("slug").asString()).isEqualTo("secured-phone");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM audit_logs "
                + "WHERE action='STOREFRONT_UPDATE'", Long.class)).isEqualTo(1L);
        assertStatus(request("DELETE", "/storefront/manage/listings/" + id, null, admin, null), 403);
        assertStatus(request("POST", "/storefront/products", Map.of(), null, null), 403);
        assertStatus(request("GET", "/products", null, null, null), 401);
    }

    @Test void publicationRequiresConfiguredPriceAndImageAndRejectsInvalidInput() throws Exception {
        String admin = login("storefront_admin");
        String id = id(request("POST", "/storefront/manage/listings",
                create(unpriced, "unpriced-phone"), admin, null));
        assertCode(request("PUT", "/storefront/manage/listings/" + id,
                update("unpriced-phone", true), admin, "\"0\""), 409, "PRICE_REQUIRED");
        assertStatus(request("GET", "/storefront/products/unpriced-phone", null, null, null), 404);
        assertCode(request("GET", "/storefront/products?unknown=x", null, null, null), 400, "INVALID_REQUEST");
        assertCode(request("POST", "/storefront/manage/listings",
                Map.of("productId", Long.toString(product), "slug", "evil-phone",
                        "shortDescription", "", "description", "", "featured", false,
                        "images", List.of(Map.of("assetPath", "https://example.invalid/img.jpg",
                                "altText", "Photo"))), admin, null), 400, "INVALID_REQUEST");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM storefront_listings", Long.class)).isEqualTo(1L);
    }

    private Map<String, Object> create(long productId, String slug) {
        return Map.of("productId", Long.toString(productId), "slug", slug,
                "shortDescription", "Fixture", "description", "A test-only electronic item",
                "featured", false, "images", images(slug));
    }

    private Map<String, Object> update(String slug, boolean published) {
        return Map.of("slug", slug, "shortDescription", "Fixture",
                "description", "A test-only electronic item", "featured", true,
                "published", published, "images", images(slug));
    }

    private List<Map<String, String>> images(String slug) {
        return List.of(Map.of("assetPath", "/product-images/" + slug + "/front.webp",
                "altText", "Front of fixture phone"));
    }

    private String login(String username) throws Exception {
        HttpClient client = HttpClient.newBuilder()
                .cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL))
                .connectTimeout(Duration.ofSeconds(5)).build();
        var csrf = client.send(HttpRequest.newBuilder(uri("/auth/csrf")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        String csrfToken = data(csrf).path("token").asString();
        var response = client.send(HttpRequest.newBuilder(uri("/auth/login"))
                .header("Origin", AuthTestSupport.ORIGIN)
                .header("X-CSRF-Token", csrfToken)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                        json.writeValueAsString(Map.of("username", username, "password", PASSWORD))))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertStatus(response, 200);
        return data(response).path("accessToken").asString();
    }

    private HttpResponse<String> request(String method, String path, Object body,
                                         String bearer, String match) throws Exception {
        var builder = HttpRequest.newBuilder(uri(path)).timeout(Duration.ofSeconds(10));
        if (bearer != null) builder.header("Authorization", "Bearer " + bearer);
        if (match != null) builder.header("If-Match", match);
        if (body != null) builder.header("Content-Type", "application/json");
        builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        return HttpClient.newHttpClient().send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://127.0.0.1:" + port + "/api/v1" + path);
    }
    private JsonNode data(HttpResponse<String> response) {
        return json.readTree(response.body()).path("data");
    }
    private String id(HttpResponse<String> response) {
        assertStatus(response, 200);
        return data(response).path("id").asString();
    }
    private void assertStatus(HttpResponse<String> response, int expected) {
        assertThat(response.statusCode()).as("HTTP status").isEqualTo(expected);
    }
    private void assertCode(HttpResponse<String> response, int expected, String code) {
        assertStatus(response, expected);
        assertThat(json.readTree(response.body()).path("code").asString()).isEqualTo(code);
    }
}
