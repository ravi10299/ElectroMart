package com.electromart;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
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
import com.electromart.auth.PasswordService;
import com.electromart.maintenance.BootstrapService;
import static org.assertj.core.api.Assertions.assertThat;

/** Real HTTP, MySQL and role tests for supplier masters and atomic stock receipts. */
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("local")
class SupplierPurchaseFlowIT {
    private static final String PASSWORD="Receipt!Fixture!9Gr4#";
    @Autowired Flyway flyway;
    @Autowired ObjectMapper json;
    @Autowired PasswordService passwords;
    @Autowired Clock clock;
    @Value("${local.server.port}") int port;
    private JdbcTemplate database;

    @DynamicPropertySource static void configure(DynamicPropertyRegistry registry) {
        AuthTestSupport.configure(registry);
    }
    @BeforeEach void setUp() {
        database=new JdbcTemplate(flyway.getConfiguration().getDataSource());
        cleanup();
        new BootstrapService(flyway,passwords,clock).provision(
                "receipt_admin",PASSWORD,"Goods receiving Admin","RECEIPTS",
                "Goods receiving shop","Disposable CI fixture");
    }
    @AfterEach void tearDown() {cleanup();}
    private void cleanup() {
        if(database==null)return;
        database.execute("DROP TRIGGER IF EXISTS reject_goods_receipt_audit");
        database.update("DELETE FROM stock_movements");
        database.update("DELETE FROM goods_receipt_lines");
        database.update("DELETE FROM goods_receipts");
        database.update("DELETE FROM stock_adjustments");
        database.update("DELETE FROM stock_balances");
        database.update("DELETE FROM suppliers");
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

    @Test void supplierMasterVersioningAndInactiveHistory() throws Exception {
        String token=login("receipt_admin");
        String gst="27AAAAA0000A1Z5";
        var created=request("POST","/suppliers",supplierPayload("Counter supply house",gst),
                token,null,null);
        status(created,200);
        String id=data(created).path("id").asString();
        assertThat(data(created).path("version").asString()).isEqualTo("0");
        assertCode(request("POST","/suppliers",supplierPayload("Same GSTIN",gst.toLowerCase()),
                token,null,null),409,"DUPLICATE_GSTIN");
        var stale=request("PUT","/suppliers/"+id,supplierPayload("Another supplier","27BBBBB0000B1Z5"),
                token,"\"1\"",null);
        assertCode(stale,409,"VERSION_CONFLICT");
        var changed=request("PUT","/suppliers/"+id,supplierPayload("Updated supply house",gst),
                token,"\"0\"",null);
        status(changed,200);
        assertThat(data(changed).path("version").asString()).isEqualTo("1");
        var deactivated=request("POST","/suppliers/"+id+"/deactivate",Map.of(),token,"\"1\"",null);
        status(deactivated,200);
        assertThat(data(deactivated).path("active").asBoolean()).isFalse();
        assertCode(request("PUT","/suppliers/"+id,supplierPayload("Should not update",gst),
                token,"\"2\"",null),409,"RESOURCE_INACTIVE");
        assertThat(data(request("GET","/suppliers/"+id,null,token,null,null))
                .path("active").asBoolean()).isFalse();
        assertThat(data(request("GET","/suppliers?active=false",null,token,null,null))
                .path("totalElements").asInt()).isEqualTo(1);
    }

    @Test void postedReceiptIncreasesStockForTwoUnitsAndPreventsDuplicateSubmission() throws Exception {
        String token=login("receipt_admin");
        String supplier=supplier(token,"Wire wholesaler");
        String pcs=product(token,"SPARK-PCS","PCS");
        String mtr=product(token,"SPARK-MTR","MTR");
        String key=UUID.randomUUID().toString();
        var body=receipt(supplier,"SUP-INV-100",List.of(
                line(pcs,"10","25.0000"),line(mtr,"2.5","12.3456")));
        var saved=request("POST","/purchases/receipts",body,token,null,key);
        status(saved,200);
        String id=data(saved).path("summary").path("id").asString();
        assertThat(data(saved).path("summary").path("totalCost").asString()).isEqualTo("280.8640");
        assertThat(data(saved).path("items").size()).isEqualTo(2);
        assertThat(data(saved).path("replayed").asBoolean()).isFalse();
        var replay=request("POST","/purchases/receipts",body,token,null,key);
        status(replay,200);
        assertThat(data(replay).path("replayed").asBoolean()).isTrue();
        assertThat(data(replay).path("summary").path("id").asString()).isEqualTo(id);
        assertCode(request("POST","/purchases/receipts",receipt(supplier,"OTHER",List.of(line(pcs,"3","1"))),
                token,null,key),409,"IDEMPOTENCY_CONFLICT");
        assertCode(request("POST","/purchases/receipts",body,token,null,UUID.randomUUID().toString()),
                409,"DUPLICATE_REFERENCE");
        var balances=request("GET","/inventory/balances",null,token,null,null);
        status(balances,200);
        assertThat(data(balances).path("items").size()).isEqualTo(2);
        assertThat(stock(pcs)).isEqualByComparingTo("10.000000");
        assertThat(stock(mtr)).isEqualByComparingTo("2.500000");
        assertThat(dbCount("goods_receipts")).isEqualTo(1);
        assertThat(dbCount("goods_receipt_lines")).isEqualTo(2);
        assertThat(dbCount("stock_movements")).isEqualTo(2);
        assertThat(dbCount("goods_receipts")).isEqualTo(
                data(request("GET","/purchases/receipts",null,token,null,null)).path("totalElements").asLong());
        var receipt=request("GET","/purchases/receipts/"+id,null,token,null,null);
        status(receipt,200);
        assertThat(data(receipt).path("summary").path("supplierName").asString()).isEqualTo("Wire wholesaler");
        assertThat(data(receipt).path("items").get(0).path("unitCost").asString()).isEqualTo("25.0000");
        var movement=request("GET","/inventory/movements?productId="+mtr,null,token,null,null);
        status(movement,200);
        assertThat(data(movement).path("items").get(0).path("sourceType").asString()).isEqualTo("GOODS_RECEIPT");
        assertThat(data(movement).path("items").get(0).path("receiptLineId").isTextual()).isTrue();
        assertThat(data(movement).path("items").get(0).path("adjustmentId").isNull()).isTrue();
        assertThat(data(balances).path("items").get(0).path("recorded").asBoolean()).isTrue();
        assertThat(data(balances).path("items").get(0).path("counted").asBoolean()).isFalse();
    }

    @Test void receiptsRejectInvalidProductsInactiveSupplierAndUnauthorisedStaff() throws Exception {
        String admin=login("receipt_admin");
        String supplier=supplier(admin,"Trusted supplier");
        String pcs=product(admin,"REC-PCS","PCS");
        String mtr=product(admin,"REC-MTR","MTR");
        assertCode(request("POST","/purchases/receipts",
                receipt(supplier,"FRACTION",List.of(line(pcs,"1.5","30"))),admin,null,UUID.randomUUID().toString()),
                400,"INVALID_QUANTITY");
        assertCode(request("POST","/purchases/receipts",
                receipt(supplier,"DUPLICATE",List.of(line(pcs,"1","2"),line(pcs,"1","2"))),
                admin,null,UUID.randomUUID().toString()),400,"DUPLICATE_PRODUCT");
        assertCode(request("POST","/purchases/receipts",
                receipt(supplier,"NEGATIVE",List.of(line(pcs,"-1","2"))),
                admin,null,UUID.randomUUID().toString()),400,"INVALID_REQUEST");
        assertCode(request("POST","/purchases/receipts",
                receipt(supplier,"TOOMUCH",List.of(line(pcs,"1","10000000000"))),
                admin,null,UUID.randomUUID().toString()),400,"INVALID_REQUEST");
        assertThat(dbCount("goods_receipts")).isZero();
        status(request("POST","/purchases/receipts",
                receipt(supplier,"FINE",List.of(line(mtr,"1.123456","10.4321"))),
                admin,null,UUID.randomUUID().toString()),200);

        database.update("INSERT INTO users (username,password_hash,display_name) "
                +"VALUES ('receipt_cashier',?,'Receiving cashier')",passwords.encode(PASSWORD));
        database.update("INSERT INTO user_roles (user_id,role_id) SELECT u.id,r.id FROM users u CROSS JOIN roles r "
                +"WHERE u.username='receipt_cashier' AND r.code='CASHIER'");
        String cashier=login("receipt_cashier");
        assertCode(request("GET","/suppliers",null,cashier,null,null),403,"FORBIDDEN");
        assertCode(request("GET","/purchases/receipts",null,cashier,null,null),403,"FORBIDDEN");
        assertCode(request("POST","/purchases/receipts",
                receipt(supplier,"CASH",List.of(line(pcs,"1","1"))),
                cashier,null,UUID.randomUUID().toString()),403,"FORBIDDEN");
        var movement=request("GET","/inventory/movements?productId="+mtr,null,cashier,null,null);
        status(movement,200);
        assertThat(data(movement).path("items").get(0).path("reason").isNull()).isTrue();
        assertThat(dbCount("goods_receipts")).isEqualTo(1);
    }

    @Test void auditFailureRollsBackReceiptAndAllStockWrites() throws Exception {
        String token=login("receipt_admin");
        String supplier=supplier(token,"Rollback supplier");
        String product=product(token,"RECEIPT-ROLL","PCS");
        database.execute("CREATE TRIGGER reject_goods_receipt_audit BEFORE INSERT ON audit_logs "
                +"FOR EACH ROW BEGIN IF NEW.action = 'GOODS_RECEIPT_POSTED' "
                +"THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'fixture rejection'; END IF; END");
        String key=UUID.randomUUID().toString();
        var body=receipt(supplier,"AUDIT-ROLL",List.of(line(product,"5","10")));
        assertCode(request("POST","/purchases/receipts",body,token,null,key),
                503,"PURCHASE_STORE_UNAVAILABLE");
        assertThat(dbCount("goods_receipts")).isZero();
        assertThat(dbCount("goods_receipt_lines")).isZero();
        assertThat(dbCount("stock_balances")).isZero();
        assertThat(dbCount("stock_movements")).isZero();
        database.execute("DROP TRIGGER reject_goods_receipt_audit");
        status(request("POST","/purchases/receipts",body,token,null,key),200);
        assertThat(stock(product)).isEqualByComparingTo("5.000000");
    }

    @Test void receiptsAndPhysicalCountsShareOneSerialStockLedger() throws Exception {
        String token=login("receipt_admin");
        String supplier=supplier(token,"Reconcile supplier");
        String product=product(token,"RECONCILE","PCS");
        var counted=request("POST","/inventory/adjustments",
                Map.of("productId",product,"countedQuantity","10","reason","Opening physical count"),
                token,"\"0\"",UUID.randomUUID().toString());
        status(counted,200);
        status(request("POST","/purchases/receipts",
                receipt(supplier,"LATER-10",List.of(line(product,"5","2"))),
                token,null,UUID.randomUUID().toString()),200);
        assertThat(stock(product)).isEqualByComparingTo("15.000000");
        assertCode(request("POST","/inventory/adjustments",
                Map.of("productId",product,"countedQuantity","14","reason","Stale cashier count"),
                token,"\"1\"",UUID.randomUUID().toString()),409,"VERSION_CONFLICT");
        status(request("POST","/inventory/adjustments",
                Map.of("productId",product,"countedQuantity","14","reason","Physical recount"),
                token,"\"2\"",UUID.randomUUID().toString()),200);
        assertThat(stock(product)).isEqualByComparingTo("14.000000");
        var history=request("GET","/inventory/movements?productId="+product,null,token,null,null);
        status(history,200);
        assertThat(data(history).path("totalElements").asLong()).isEqualTo(3);
        assertThat(data(history).path("items").get(0).path("sourceType").asString()).isEqualTo("PHYSICAL_COUNT");
        assertThat(data(history).path("items").get(1).path("sourceType").asString()).isEqualTo("GOODS_RECEIPT");
        assertThat(data(history).path("items").get(2).path("sourceType").asString()).isEqualTo("PHYSICAL_COUNT");
    }

    @Test void concurrentReceiptsForSameProductBothPostOnce() throws Exception {
        String token=login("receipt_admin");
        String supplier=supplier(token,"Concurrent supplier");
        String product=product(token,"RECEIPT-RACE","PCS");
        try(var pool=Executors.newFixedThreadPool(2)) {
            var first=pool.submit(()->request("POST","/purchases/receipts",
                    receipt(supplier,"CONCURRENT-A",List.of(line(product,"1","1"))),
                    token,null,UUID.randomUUID().toString()));
            var second=pool.submit(()->request("POST","/purchases/receipts",
                    receipt(supplier,"CONCURRENT-B",List.of(line(product,"1","1"))),
                    token,null,UUID.randomUUID().toString()));
            status(first.get(15,TimeUnit.SECONDS),200);
            status(second.get(15,TimeUnit.SECONDS),200);
        }
        assertThat(stock(product)).isEqualByComparingTo("2.000000");
        assertThat(dbCount("stock_movements")).isEqualTo(2);
    }

    private Map<String,Object> supplierPayload(String name,String gstin) {
        Map<String,Object> body=new LinkedHashMap<>();
        body.put("name",name);body.put("phone","+91 99887 76655");
        body.put("gstin",gstin);body.put("address","Supplier test address");
        return body;
    }
    private String supplier(String token,String name) throws Exception {
        return id(request("POST","/suppliers",Map.of("name",name),token,null,null));
    }
    private String product(String token,String sku,String unitCode) throws Exception {
        String category=id(request("POST","/categories",Map.of("name","Category "+sku),token,null,null));
        String tax=id(request("POST","/tax-rates",Map.of("code","TAX_"+sku,"rate","0",
                "effectiveFrom","2026-01-01"),token,null,null));
        String unit=database.queryForObject("SELECT CAST(id AS CHAR) FROM units WHERE code=?",String.class,unitCode);
        return id(request("POST","/products",Map.of("sku",sku,"name","Product "+sku,
                "categoryId",category,"baseUnitId",unit,"taxRateId",tax,"warrantyMonths",0),token,null,null));
    }
    private static Map<String,Object> line(String product,String quantity,String cost) {
        return Map.of("productId",product,"quantity",quantity,"unitCost",cost);
    }
    private Map<String,Object> receipt(String supplier,String reference,List<Map<String,Object>> lines) {
        return Map.of("supplierId",supplier,"documentReference",reference,"documentDate","2026-12-01","items",lines);
    }
    private String login(String username) throws Exception {
        var client=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL))
                .connectTimeout(Duration.ofSeconds(5)).build();
        var csrf=client.send(HttpRequest.newBuilder(uri("/auth/csrf")).GET().build(),HttpResponse.BodyHandlers.ofString());
        var response=client.send(HttpRequest.newBuilder(uri("/auth/login")).header("Origin",AuthTestSupport.ORIGIN)
                .header("X-CSRF-Token",data(csrf).path("token").asString())
                .header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(
                        Map.of("username",username,"password",PASSWORD)))).build(),
                HttpResponse.BodyHandlers.ofString());
        status(response,200);
        return data(response).path("accessToken").asString();
    }
    private HttpResponse<String> request(String method,String path,Object body,
            String token,String match,String key) throws Exception {
        var builder=HttpRequest.newBuilder(uri(path)).timeout(Duration.ofSeconds(15));
        if(token!=null)builder.header("Authorization","Bearer "+token);
        if(match!=null)builder.header("If-Match",match);
        if(key!=null)builder.header("Idempotency-Key",key);
        if(body!=null)builder.header("Content-Type","application/json");
        builder.method(method,body==null?HttpRequest.BodyPublishers.noBody()
                :HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        return HttpClient.newHttpClient().send(builder.build(),HttpResponse.BodyHandlers.ofString());
    }
    private URI uri(String path) {return URI.create("http://127.0.0.1:"+port+"/api/v1"+path);}
    private JsonNode data(HttpResponse<String> response) {return json.readTree(response.body()).path("data");}
    private String id(HttpResponse<String> response) {status(response,200);return data(response).path("id").asString();}
    private void status(HttpResponse<String> response,int expected) {assertThat(response.statusCode()).isEqualTo(expected);}
    private void assertCode(HttpResponse<String> response,int status,String code) {
        status(response,status);
        assertThat(json.readTree(response.body()).path("code").asString()).isEqualTo(code);
    }
    private java.math.BigDecimal stock(String product) {
        return database.queryForObject("SELECT quantity FROM stock_balances WHERE product_id=?",
                java.math.BigDecimal.class,product);
    }
    private long dbCount(String table) {return database.queryForObject("SELECT COUNT(*) FROM "+table,Long.class);}
}
