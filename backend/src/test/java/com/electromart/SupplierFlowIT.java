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
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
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

/** Full auth, HTTP, MySQL, RBAC, uniqueness and atomic audit supplier regression tests. */
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("local")
class SupplierFlowIT {
    private static final String PASSWORD="Supplier!Fixture!9Gr4#";
    @Autowired Flyway flyway;
    @Autowired ObjectMapper json;
    @Autowired PasswordService passwords;
    @Autowired Clock clock;
    @Value("${local.server.port}") int port;
    private JdbcTemplate db;

    @DynamicPropertySource static void configure(DynamicPropertyRegistry registry) {
        AuthTestSupport.configure(registry);
    }
    @BeforeEach void setup() {
        db=new JdbcTemplate(flyway.getConfiguration().getDataSource());
        clean();
        new BootstrapService(flyway,passwords,clock).provision(
            "supplier_admin",PASSWORD,"Supplier fixture admin","SUPTEST","Supplier fixture shop","Disposable fixture");
    }
    @AfterEach void after() {clean();}
    private void clean() {
        if(db==null) return;
        db.execute("DROP TRIGGER IF EXISTS reject_supplier_audit");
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
        db.update("UPDATE units SET created_by=NULL,updated_by=NULL,active=TRUE,version=0 WHERE code IN ('PCS','MTR','BOX')");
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

    @Test void createSearchEditDeactivateAndHistoryAreScopedAndVersioned() throws Exception {
        String token=login("supplier_admin");
        String id=create(token,"Shree Electricals","09abcde1234f1z2");
        var loaded=request("GET","/suppliers/"+id,null,token,null);
        ok(loaded,200);
        assertThat(data(loaded).path("gstin").asString()).isEqualTo("09ABCDE1234F1Z2");
        assertThat(loaded.headers().firstValue("ETag")).contains("\"0\"");
        var list=request("GET","/suppliers?search="+URLEncoder.encode("Shree",StandardCharsets.UTF_8),
            null,token,null);
        ok(list,200);
        assertThat(data(list).path("totalElements").asInt()).isEqualTo(1);
        assertThat(data(list).path("items").get(0).path("id").asString()).isEqualTo(id);
        assertThat(data(list).path("items").get(0).path("version").asString()).isEqualTo("0");

        ok(request("PUT","/suppliers/"+id,input("Shree Electric Supply",null),token,"\"0\""),200);
        statusCode(request("PUT","/suppliers/"+id,input("Stale attempt",null),token,"\"0\""),409,"VERSION_CONFLICT");
        assertThat(data(request("GET","/suppliers/"+id,null,token,null)).path("name").asString())
            .isEqualTo("Shree Electric Supply");
        ok(request("POST","/suppliers/"+id+"/deactivate",Map.of(),token,"\"1\""),200);
        var inactive=request("GET","/suppliers?active=false",null,token,null);
        ok(inactive,200);
        assertThat(data(inactive).path("totalElements").asInt()).isEqualTo(1);
        statusCode(request("PUT","/suppliers/"+id,input("Reactivated?",null),token,"\"2\""),409,"RESOURCE_INACTIVE");
        statusCode(request("POST","/suppliers",input("Shree Electric Supply",null),token,null),409,"DUPLICATE_SUPPLIER");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE entity_type='SUPPLIERS'",Long.class))
            .isEqualTo(3);
        String details=db.queryForObject("SELECT details FROM audit_logs WHERE action='SUPPLIER_CREATE'",String.class);
        assertThat(details).doesNotContain("09ABCDE", "90000", "Varanasi", "password");
    }

    @Test void duplicateNamesAndTaxIdsBlockAcrossActiveAndInactiveSuppliers() throws Exception {
        String token=login("supplier_admin");
        String one=create(token,"Harsha Electric","09ABCDE1234F1Z2");
        statusCode(request("POST","/suppliers",input("hArShA ElEcTrIc",null),token,null),409,"DUPLICATE_SUPPLIER");
        statusCode(request("POST","/suppliers",input("Other Supplier","09ABCDE1234F1Z2"),token,null),
            409,"DUPLICATE_SUPPLIER");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM suppliers",Long.class)).isEqualTo(1);
        ok(request("POST","/suppliers/"+one+"/deactivate",Map.of(),token,"\"0\""),200);
        statusCode(request("POST","/suppliers",input("Fresh Shop","09ABCDE1234F1Z2"),token,null),
            409,"DUPLICATE_SUPPLIER");
        ok(request("POST","/suppliers",input("No GSTIN",null),token,null),200);
        ok(request("POST","/suppliers",input("Second without GSTIN",null),token,null),200);
    }

    @Test void cashierIsDeniedEvenForReadAndInvalidBodiesDoNotWrite() throws Exception {
        String admin=login("supplier_admin");
        db.update("INSERT INTO users (username,password_hash,display_name) VALUES ('supplier_cashier',?,'Cashier')",
            passwords.encode(PASSWORD));
        db.update("INSERT INTO user_roles (user_id,role_id) SELECT u.id,r.id FROM users u CROSS JOIN roles r "
            +"WHERE u.username='supplier_cashier' AND r.code='CASHIER'");
        String cashier=login("supplier_cashier");
        statusCode(request("GET","/suppliers",null,cashier,null),403,"FORBIDDEN");
        statusCode(request("POST","/suppliers",input("Bad","09ABCDE1234F1Z2"),cashier,null),403,"FORBIDDEN");
        statusCode(request("POST","/suppliers",Map.of("name","Incomplete"),admin,null),400,"INVALID_REQUEST");
        statusCode(request("GET","/suppliers?active=no",null,admin,null),400,"INVALID_REQUEST");
        statusCode(request("GET","/suppliers?page=0&page=1",null,admin,null),400,"INVALID_REQUEST");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM suppliers",Long.class)).isZero();
    }

    @Test void auditFailureRollsBackSupplierAndCanRetry() throws Exception {
        String token=login("supplier_admin");
        db.execute("CREATE TRIGGER reject_supplier_audit BEFORE INSERT ON audit_logs FOR EACH ROW "
            +"BEGIN IF NEW.action = 'SUPPLIER_CREATE' THEN SIGNAL SQLSTATE '45000' "
            +"SET MESSAGE_TEXT = 'fixture audit rejection'; END IF; END");
        statusCode(request("POST","/suppliers",input("Audit rollback",null),token,null),
            503,"SUPPLIER_STORE_UNAVAILABLE");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM suppliers",Long.class)).isZero();
        db.execute("DROP TRIGGER reject_supplier_audit");
        ok(request("POST","/suppliers",input("Audit rollback",null),token,null),200);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM suppliers",Long.class)).isEqualTo(1);
    }

    @Test void supplierRowsAreHiddenFromOtherShops() throws Exception {
        String token=login("supplier_admin");
        String localId=create(token,"Local supplier",null);
        db.update("INSERT INTO shops (code,name,address) VALUES ('OTHER_SHOP','Other Shop','Different location')");
        long other=db.queryForObject("SELECT id FROM shops WHERE code='OTHER_SHOP'",Long.class);
        db.update("INSERT INTO suppliers (shop_id,name,active,version,created_at,updated_at,created_by,updated_by)"
                +" SELECT ?, 'Private supplier',TRUE,0,CURRENT_TIMESTAMP(6),CURRENT_TIMESTAMP(6),id,id FROM users"
                +" WHERE username='supplier_admin'",other);
        Long privateId=db.queryForObject("SELECT id FROM suppliers WHERE shop_id=?",Long.class,other);
        statusCode(request("GET","/suppliers/"+privateId,null,token,null),404,"NOT_FOUND");
        assertThat(data(request("GET","/suppliers",null,token,null)).path("totalElements").asInt()).isEqualTo(1);
        assertThat(data(request("GET","/suppliers/"+localId,null,token,null)).path("name").asString())
            .isEqualTo("Local supplier");
    }

    private String create(String token,String name,String gstin) throws Exception {
        var response=request("POST","/suppliers",input(name,gstin),token,null);
        ok(response,200);return data(response).path("id").asString();
    }
    private Map<String,Object> input(String name,String gstin) {
        Map<String,Object> body=new LinkedHashMap<>();
        body.put("name",name);body.put("phone","+91 90000 00000");body.put("gstin",gstin);
        body.put("address","Varanasi");
        return body;
    }
    private String login(String username) throws Exception {
        var client=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL))
            .connectTimeout(Duration.ofSeconds(5)).build();
        var csrf=client.send(HttpRequest.newBuilder(uri("/auth/csrf")).GET().build(),HttpResponse.BodyHandlers.ofString());
        var response=client.send(HttpRequest.newBuilder(uri("/auth/login")).header("Origin",AuthTestSupport.ORIGIN)
            .header("X-CSRF-Token",data(csrf).path("token").asString()).header("Content-Type","application/json")
            .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(
                Map.of("username",username,"password",PASSWORD)))).build(),HttpResponse.BodyHandlers.ofString());
        ok(response,200);
        return data(response).path("accessToken").asString();
    }
    private HttpResponse<String> request(String method,String path,Object body,String token,String match) throws Exception {
        var builder=HttpRequest.newBuilder(uri(path)).timeout(Duration.ofSeconds(10));
        if(token!=null)builder.header("Authorization","Bearer "+token);
        if(match!=null)builder.header("If-Match",match);
        if(body!=null)builder.header("Content-Type","application/json");
        builder.method(method,body==null?HttpRequest.BodyPublishers.noBody():
            HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        return HttpClient.newHttpClient().send(builder.build(),HttpResponse.BodyHandlers.ofString());
    }
    private URI uri(String path) {return URI.create("http://127.0.0.1:"+port+"/api/v1"+path);}
    private JsonNode data(HttpResponse<String> response) {return json.readTree(response.body()).path("data");}
    private void ok(HttpResponse<String> response,int expected) {
        assertThat(response.statusCode()).as("HTTP response: "+response.body()).isEqualTo(expected);
    }
    private void statusCode(HttpResponse<String> response,int status,String code) {
        ok(response,status);
        assertThat(json.readTree(response.body()).path("code").asString()).isEqualTo(code);
    }
}
