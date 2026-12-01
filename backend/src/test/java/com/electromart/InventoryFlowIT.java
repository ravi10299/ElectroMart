package com.electromart;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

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

/** Real HTTP/MySQL stock count evidence, isolated from every shop database. */
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("local")
class InventoryFlowIT {
    private static final String PASSWORD="Inventory!Fixture!9Gr4#";
    @Autowired Flyway flyway;
    @Autowired ObjectMapper json;
    @Autowired PasswordService passwords;
    @Autowired Clock clock;
    @Value("${local.server.port}") int port;
    private JdbcTemplate database;

    @DynamicPropertySource static void configure(DynamicPropertyRegistry registry) {
        AuthTestSupport.configure(registry);
    }

    @BeforeEach void setup() {
        database=new JdbcTemplate(flyway.getConfiguration().getDataSource());
        cleanup();
        new BootstrapService(flyway,passwords,clock).provision(
            "inventory_admin",PASSWORD,"Inventory test Admin","INV","Inventory shop","Disposable CI fixture");
    }
    @AfterEach void cleanupAfter() { cleanup(); }
    private void cleanup() {
        if(database==null)return;
        database.execute("DROP TRIGGER IF EXISTS reject_stock_audit");
        database.update("DELETE FROM stock_movements");
        database.update("DELETE FROM stock_adjustments");
        database.update("DELETE FROM stock_balances");
        database.update("DELETE FROM product_barcodes");
        database.update("DELETE FROM product_prices");
        database.update("DELETE FROM product_units");
        database.update("DELETE FROM products");
        database.update("DELETE FROM categories");
        database.update("DELETE FROM brands");
        database.update("DELETE FROM tax_rates");
        database.update("DELETE FROM units WHERE code NOT IN ('PCS','MTR','BOX')");
        database.update("UPDATE units SET created_by=NULL,updated_by=NULL,active=TRUE,version=0 WHERE code IN ('PCS','MTR','BOX')");
        database.update("DELETE FROM audit_logs");
        database.update("UPDATE refresh_tokens SET consumed_at=NULL,replaced_by_id=NULL");
        database.update("DELETE FROM refresh_tokens");
        database.update("DELETE FROM auth_sessions");
        database.update("DELETE FROM user_roles");
        database.update("UPDATE shops SET created_by=NULL,updated_by=NULL");
        database.update("UPDATE users SET created_by=NULL,updated_by=NULL");
        database.update("DELETE FROM shops");
        database.update("DELETE FROM users");
    }

    @Test void countCreatesBalanceAndImmutableMovementWithoutRepeat() throws Exception {
        String token=login("inventory_admin");
        String product=product(token,"INVCOUNT","PCS");
        var initial=request("GET","/inventory/balances",null,token,null,null);
        assertStatus(initial,200);
        assertThat(data(initial).path("items").get(0).path("counted").asBoolean()).isFalse();
        assertThat(data(initial).path("items").get(0).path("quantity").asString()).isEqualTo("0.000000");
        String key=UUID.randomUUID().toString();
        var first=request("POST","/inventory/adjustments",count(product,"12","Opening stock"),token,"\"0\"",key);
        assertStatus(first,200);
        assertThat(data(first).path("beforeQuantity").asString()).isEqualTo("0.000000");
        assertThat(data(first).path("afterQuantity").asString()).isEqualTo("12.000000");
        assertThat(data(first).path("delta").asString()).isEqualTo("12.000000");
        assertThat(data(first).path("replayed").asBoolean()).isFalse();
        assertThat(first.headers().firstValue("ETag")).contains("\"1\"");
        var replay=request("POST","/inventory/adjustments",count(product,"12","Opening stock"),token,"\"0\"",key);
        assertStatus(replay,200);
        assertThat(data(replay).path("replayed").asBoolean()).isTrue();
        assertThat(data(replay).path("adjustmentId").asString()).isEqualTo(data(first).path("adjustmentId").asString());
        assertCode(request("POST","/inventory/adjustments",count(product,"13","New count"),token,"\"0\"",key),
            409,"IDEMPOTENCY_CONFLICT");
        assertCode(request("POST","/inventory/adjustments",count(product,"10","Stale quantity"),token,"\"0\"",
            UUID.randomUUID().toString()),409,"VERSION_CONFLICT");
        assertStatus(request("POST","/inventory/adjustments",count(product,"9","Correct count"),token,"\"1\"",
            UUID.randomUUID().toString()),200);
        var now=request("GET","/inventory/balances",null,token,null,null);
        assertThat(data(now).path("items").get(0).path("counted").asBoolean()).isTrue();
        assertThat(data(now).path("items").get(0).path("quantity").asString()).isEqualTo("9.000000");
        var history=request("GET","/inventory/movements?productId="+product,null,token,null,null);
        assertStatus(history,200);
        assertThat(data(history).path("totalElements").asInt()).isEqualTo(2);
        assertThat(data(history).path("items").get(0).path("delta").asString()).isEqualTo("-3.000000");
        assertThat(dbCount("stock_movements")).isEqualTo(2);
        assertThat(dbCount("stock_adjustments")).isEqualTo(2);
        assertThat(dbCount("audit_logs")).isGreaterThanOrEqualTo(3);
    }

    @Test void sameCountAndZeroDoNotInventMovementButRemainAudited() throws Exception {
        String token=login("inventory_admin");
        String product=product(token,"INVSAME","PCS");
        assertStatus(request("POST","/inventory/adjustments",count(product,"0","Opening count confirmed"),token,
            "\"0\"",UUID.randomUUID().toString()),200);
        assertThat(dbCount("stock_movements")).isZero();
        assertThat(dbCount("stock_adjustments")).isEqualTo(1);
        assertStatus(request("POST","/inventory/adjustments",count(product,"0","Verified again"),token,
            "\"1\"",UUID.randomUUID().toString()),200);
        assertThat(dbCount("stock_movements")).isZero();
        assertThat(dbCount("stock_adjustments")).isEqualTo(2);
    }

    @Test void stockQuantityAndRoleRestrictionsAreEnforced() throws Exception {
        String admin=login("inventory_admin");
        String pieces=product(admin,"INVPCS","PCS");
        String metres=product(admin,"INVMTR","MTR");
        assertCode(request("POST","/inventory/adjustments",count(pieces,"1.5","Not whole"),admin,
            "\"0\"",UUID.randomUUID().toString()),400,"INVALID_REQUEST");
        assertCode(request("POST","/inventory/adjustments",count(pieces,"-1","Negative"),admin,
            "\"0\"",UUID.randomUUID().toString()),400,"INVALID_REQUEST");
        assertCode(request("POST","/inventory/adjustments",count(metres,"1.1234567","Too precise"),admin,
            "\"0\"",UUID.randomUUID().toString()),400,"INVALID_REQUEST");
        assertStatus(request("POST","/inventory/adjustments",count(metres,"1.123456","Fractional metres"),admin,
            "\"0\"",UUID.randomUUID().toString()),200);
        database.update("INSERT INTO users (username,password_hash,display_name) VALUES ('inventory_cashier',?,'Cashier')",
            passwords.encode(PASSWORD));
        database.update("INSERT INTO user_roles (user_id,role_id) SELECT u.id,r.id FROM users u CROSS JOIN roles r "
            +"WHERE u.username='inventory_cashier' AND r.code='CASHIER'");
        String cashier=login("inventory_cashier");
        assertStatus(request("GET","/inventory/balances",null,cashier,null,null),200);
        assertCode(request("POST","/inventory/adjustments",count(metres,"2","Cashier unauthorized"),cashier,
            "\"1\"",UUID.randomUUID().toString()),403,"FORBIDDEN");
        assertStatus(request("GET","/inventory/movements?productId="+metres,null,cashier,null,null),200);
        assertThat(data(request("GET","/inventory/movements?productId="+metres,null,cashier,null,null))
            .path("items").get(0).path("reason").isNull()).isTrue();
        assertThat(dbCount("stock_adjustments")).isEqualTo(1);
    }

    @Test void failedAuditRollsBackStockAndRequestKey() throws Exception {
        String admin=login("inventory_admin");
        String product=product(admin,"INVROLL","PCS");
        database.execute("CREATE TRIGGER reject_stock_audit BEFORE INSERT ON audit_logs FOR EACH ROW "
                +"BEGIN IF NEW.action = 'STOCK_COUNT_POSTED' THEN SIGNAL SQLSTATE '45000' "
                +"SET MESSAGE_TEXT = 'fixture rejection'; END IF; END");
        String key=UUID.randomUUID().toString();
        assertCode(request("POST","/inventory/adjustments",count(product,"3","Rollback"),admin,
            "\"0\"",key),503,"INVENTORY_STORE_UNAVAILABLE");
        assertThat(dbCount("stock_balances")).isZero();
        assertThat(dbCount("stock_adjustments")).isZero();
        assertThat(dbCount("stock_movements")).isZero();
        database.execute("DROP TRIGGER reject_stock_audit");
        assertStatus(request("POST","/inventory/adjustments",count(product,"3","Rollback"),admin,
            "\"0\"",key),200);
    }

    private String product(String token,String sku,String unitCode) throws Exception {
        String cat=id(request("POST","/categories",Map.of("name","Cat "+sku),token,null,null));
        String tax=id(request("POST","/tax-rates",Map.of("code","TX_"+sku,"rate","0","effectiveFrom","2026-01-01"),
            token,null,null));
        String unit=database.queryForObject("SELECT CAST(id AS CHAR) FROM units WHERE code=?",String.class,unitCode);
        return id(request("POST","/products",Map.of("sku",sku,"name","Item "+sku,"categoryId",cat,
                "baseUnitId",unit,"taxRateId",tax,"warrantyMonths",0),token,null,null));
    }
    private String login(String username) throws Exception {
        var client=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL))
            .connectTimeout(Duration.ofSeconds(5)).build();
        var csrf=client.send(HttpRequest.newBuilder(uri("/auth/csrf")).GET().build(),HttpResponse.BodyHandlers.ofString());
        var response=client.send(HttpRequest.newBuilder(uri("/auth/login")).header("Origin",AuthTestSupport.ORIGIN)
            .header("X-CSRF-Token",data(csrf).path("token").asString()).header("Content-Type","application/json")
            .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(
                Map.of("username",username,"password",PASSWORD)))).build(),HttpResponse.BodyHandlers.ofString());
        assertStatus(response,200);
        return data(response).path("accessToken").asString();
    }
    private HttpResponse<String> request(String method,String path,Object body,String token,
            String match,String key) throws Exception {
        var builder=HttpRequest.newBuilder(uri(path)).timeout(Duration.ofSeconds(10));
        if(token!=null)builder.header("Authorization","Bearer "+token);
        if(match!=null)builder.header("If-Match",match);
        if(key!=null)builder.header("Idempotency-Key",key);
        if(body!=null)builder.header("Content-Type","application/json");
        builder.method(method,body==null?HttpRequest.BodyPublishers.noBody()
            :HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        return HttpClient.newHttpClient().send(builder.build(),HttpResponse.BodyHandlers.ofString());
    }
    private static Map<String,Object> count(String product,String quantity,String reason) {
        return Map.of("productId",product,"countedQuantity",quantity,"reason",reason);
    }
    private URI uri(String path) {return URI.create("http://127.0.0.1:"+port+"/api/v1"+path);}
    private JsonNode data(HttpResponse<String> response) {return json.readTree(response.body()).path("data");}
    private String id(HttpResponse<String> response) {assertStatus(response,200);return data(response).path("id").asString();}
    private void assertStatus(HttpResponse<String> response,int expected) {assertThat(response.statusCode()).isEqualTo(expected);}
    private void assertCode(HttpResponse<String> response,int expected,String code) {
        assertStatus(response,expected);
        assertThat(json.readTree(response.body()).path("code").asString()).isEqualTo(code);
    }
    private long dbCount(String table) {return database.queryForObject("SELECT COUNT(*) FROM "+table,Long.class);}
}
