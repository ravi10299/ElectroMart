package com.electromart.inventory;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.dao.DataAccessException;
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
import com.electromart.inventory.InventoryModels.*;

/** First inventory milestone: actual physical counts, not unbacked purchase/sale postings. */
@Service
public class InventoryService {
    private static final long MAX_SAFE = 9_007_199_254_740_991L;
    private static final String PRODUCTS = " FROM products p JOIN categories c ON c.id=p.category_id "
            + "LEFT JOIN brands b ON b.id=p.brand_id JOIN units u ON u.id=p.base_unit_id "
            + "JOIN tax_rates t ON t.id=p.tax_rate_id";
    private static final String VISIBLE = "p.active=TRUE AND c.active=TRUE AND u.active=TRUE "
            + "AND t.active=TRUE AND (b.id IS NULL OR b.active=TRUE)";
    private final JdbcTemplate jdbc;
    private final AuthOperations auth;
    private final ObjectMapper json;
    private final Clock clock;
    private final TransactionTemplate transaction;

    public InventoryService(JdbcTemplate jdbc, AuthOperations auth, ObjectMapper json,
            Clock clock, PlatformTransactionManager manager) {
        this.jdbc=jdbc; this.auth=auth; this.json=json; this.clock=clock;
        this.transaction=new TransactionTemplate(manager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        transaction.setTimeout(15);
    }

    public Page<Balance> balances(AuthPrincipal actor, Query query) {
        return run(actor,false,false,current -> {
            String where=" WHERE 1=1";
            List<Object> terms=new ArrayList<>();
            if (cashier(current)) where+=" AND "+VISIBLE;
            if (!query.search().isEmpty()) {
                where+=" AND (p.name LIKE ? ESCAPE '!' OR p.sku LIKE ? ESCAPE '!')";
                String pattern=CatalogValidation.like(query.search());
                terms.add(pattern);terms.add(pattern);
            }
            long total=count("SELECT COUNT(*)"+PRODUCTS+where,terms.toArray());
            List<Object> args=new ArrayList<>();
            args.add(current.shopId());args.add(current.shopId());args.addAll(terms);
            args.add(query.size()); args.add((long)query.page()*query.size());
            String columns="SELECT p.id AS product_id,p.sku,p.name,u.code AS unit_code,u.fractional,p.active,(sb.id IS NOT NULL) AS recorded,"
                    + "EXISTS (SELECT 1 FROM stock_adjustments sc WHERE sc.shop_id=? AND sc.product_id=p.id) AS counted,"
                    + "COALESCE(sb.quantity,0) AS quantity,COALESCE(sb.version,0) AS version";
            List<Balance> values=jdbc.query(columns+PRODUCTS+
                    " LEFT JOIN stock_balances sb ON sb.product_id=p.id AND sb.shop_id=?"
                    + where+" ORDER BY p.id DESC LIMIT ? OFFSET ?",
                    (rs,n)->new Balance(rs.getString("product_id"),rs.getString("sku"),
                            rs.getString("name"),rs.getString("unit_code"),rs.getBoolean("fractional"),
                            rs.getBoolean("active"),rs.getBoolean("recorded"),rs.getBoolean("counted"),qty(rs,"quantity"),rs.getString("version")),
                    args.toArray());
            return new Page<>(values,query.page(),query.size(),total);
        });
    }

    public Page<Movement> movements(AuthPrincipal actor,long productId,Query query) {
        return run(actor,false,false,current -> {
            Product product=requireProduct(productId);
            if (cashier(current)&&!product.visible()) throw missing();
            long total=count("SELECT COUNT(*) FROM stock_movements WHERE shop_id=? AND product_id=?",
                    current.shopId(),productId);
            List<Movement> rows=jdbc.query(
                "SELECT m.id,m.product_id,m.adjustment_id,m.receipt_line_id,"
                + "m.quantity_delta,m.balance_after,m.occurred_at,a.reason AS count_reason,"
                + "r.supplier_name,r.document_reference "
                + "FROM stock_movements m "
                + "LEFT JOIN stock_adjustments a ON a.id=m.adjustment_id "
                + "LEFT JOIN goods_receipt_lines rl ON rl.id=m.receipt_line_id "
                + "LEFT JOIN goods_receipts r ON r.id=rl.receipt_id "
                + "WHERE m.shop_id=? AND m.product_id=? ORDER BY m.id DESC LIMIT ? OFFSET ?",
                (rs,n)->{
                    String receiptLineId=rs.getString("receipt_line_id");
                    String source=receiptLineId==null?"PHYSICAL_COUNT":"GOODS_RECEIPT";
                    String reason=receiptLineId==null?rs.getString("count_reason")
                            :"Received from "+rs.getString("supplier_name")+" / "+rs.getString("document_reference");
                    return new Movement(rs.getString("id"),rs.getString("product_id"),
                            rs.getString("adjustment_id"),receiptLineId,source,
                            qty(rs,"quantity_delta"),qty(rs,"balance_after"),
                            rs.getTimestamp("occurred_at").toInstant(),cashier(current)?null:reason);
                },
                current.shopId(),productId,query.size(),(long)query.page()*query.size());
            return new Page<>(rows,query.page(),query.size(),total);
        });
    }

    public CountResult count(AuthPrincipal actor, CountInput input,long expected,String key,String correlation) {
        return run(actor,true,true,current -> {
            Product product=requireProduct(input.productId());
            if (!product.visible()) throw new AuthFailure(409,"RESOURCE_INACTIVE",
                    "Only an active product with active catalogue references can be counted.");
            if (!product.fractional() && input.countedQuantity().stripTrailingZeros().scale()>0) {
                throw InventoryValidation.invalid();
            }
            String fingerprint=hash(input.productId()+"|"+expected+"|"+
                    input.countedQuantity().toPlainString()+"|"+input.reason());
            List<AdjustmentRow> previous=jdbc.query(
                    "SELECT id,product_id,request_hash,previous_quantity,counted_quantity,quantity_delta,"
                    + "balance_version,posted_at FROM stock_adjustments WHERE shop_id=? AND actor_id=? AND request_key=?",
                    ADJUSTMENT_MAPPER,current.shopId(),current.userId(),key);
            if (!previous.isEmpty()) {
                AdjustmentRow row=previous.getFirst();
                if (!row.hash().equals(fingerprint)) throw new AuthFailure(409,"IDEMPOTENCY_CONFLICT",
                        "This request key already belongs to a different physical count.");
                return result(row,true);
            }
            List<BalanceRow> balances=jdbc.query(
                    "SELECT quantity,version FROM stock_balances WHERE shop_id=? AND product_id=? FOR UPDATE",
                    (rs,n)->new BalanceRow(rs.getBigDecimal("quantity"),rs.getLong("version")),
                    current.shopId(),input.productId());
            BalanceRow before=balances.isEmpty()?new BalanceRow(BigDecimal.ZERO.setScale(6),0L):balances.getFirst();
            if (before.version()!=expected || expected==Long.MAX_VALUE) throw new AuthFailure(409,"VERSION_CONFLICT",
                    "This stock balance changed. Reload it before posting the physical count.");
            BigDecimal delta=input.countedQuantity().subtract(before.quantity());
            long next=expected+1;
            Timestamp at=Timestamp.from(clock.instant());
            if (balances.isEmpty()) {
                jdbc.update("INSERT INTO stock_balances (shop_id,product_id,quantity,version,updated_at,updated_by) "
                        + "VALUES (?,?,?,1,?,?)",current.shopId(),input.productId(),input.countedQuantity(),at,current.userId());
            } else {
                int updated=jdbc.update("UPDATE stock_balances SET quantity=?,version=?,updated_at=?,updated_by=? "
                                + "WHERE shop_id=? AND product_id=? AND version=?",
                        input.countedQuantity(),next,at,current.userId(),current.shopId(),input.productId(),expected);
                if (updated!=1) throw unavailable();
            }
            long id=insert("INSERT INTO stock_adjustments (shop_id,product_id,actor_id,request_key,request_hash,"
                            + "expected_version,balance_version,counted_quantity,previous_quantity,quantity_delta,reason,posted_at) "
                            + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                    current.shopId(),input.productId(),current.userId(),key,fingerprint,expected,next,
                    input.countedQuantity(),before.quantity(),delta,input.reason(),at);
            if (delta.signum()!=0) {
                insert("INSERT INTO stock_movements (shop_id,product_id,adjustment_id,quantity_delta,balance_after,occurred_at) "
                        + "VALUES (?,?,?,?,?,?)",current.shopId(),input.productId(),id,delta,input.countedQuantity(),at);
            }
            Map<String,Object> details=new LinkedHashMap<>();
            details.put("productId",Long.toString(input.productId()));
            details.put("beforeQuantity",before.quantity().setScale(6).toPlainString());
            details.put("afterQuantity",input.countedQuantity().toPlainString());
            details.put("delta",delta.setScale(6).toPlainString());
            details.put("balanceVersion",Long.toString(next));
            details.put("reason",input.reason());
            String correlationId=correlation!=null&&correlation.matches("[A-Za-z0-9-]{1,100}")
                    ?correlation:UUID.randomUUID().toString();
            jdbc.update("INSERT INTO audit_logs (shop_id,actor_id,action,outcome,entity_type,entity_id,correlation_id,"
                            + "session_family_id,details,occurred_at) "
                            + "VALUES (?,?,?,'SUCCESS','STOCK_ADJUSTMENTS',?,?,?,?,?)",
                    current.shopId(),current.userId(),"STOCK_COUNT_POSTED",id,correlationId,
                    current.sessionId(),json.writeValueAsString(details),at);
            return new CountResult(Long.toString(id),Long.toString(input.productId()),
                    before.quantity().setScale(6).toPlainString(),input.countedQuantity().toPlainString(),
                    delta.setScale(6).toPlainString(),Long.toString(next),at.toInstant(),false);
        });
    }

    private Product requireProduct(long id) {
        List<Product> rows=jdbc.query("SELECT p.id,u.fractional,("+VISIBLE+") AS visible "+PRODUCTS+
                        " WHERE p.id=?",
                (rs,n)->new Product(rs.getBoolean("fractional"),rs.getBoolean("visible")),id);
        if (rows.isEmpty()) throw missing();
        if (rows.size()!=1) throw unavailable();
        return rows.getFirst();
    }
    private <T> T run(AuthPrincipal actor,boolean management,boolean write,Function<AuthPrincipal,T> action) {
        try {
            T value=transaction.execute(status->{
                if (actor==null) throw AuthFailure.unauthenticated();
                AuthPrincipal current=auth.authenticate(actor.userId(),actor.sessionId(),actor.shopId(),actor.securityVersion());
                if (current.mustChangePassword()) throw new AuthFailure(403,"PASSWORD_CHANGE_REQUIRED",
                        "Change your password before opening inventory.");
                if (!current.permissions().contains(management?"inventory:adjust":"inventory:read")
                        || management&&!Set.of("ADMIN","MANAGER").contains(current.role())) {
                    throw new AuthFailure(403,"FORBIDDEN","Inventory access is not permitted.");
                }
                List<Long> fence=jdbc.queryForList("SELECT id FROM catalog_write_lock WHERE id=1 FOR "+
                        (write?"UPDATE":"SHARE"),Long.class);
                if (fence.size()!=1) throw unavailable();
                live(current);
                T answer=action.apply(current);
                live(current);
                return answer;
            });
            if (value==null) throw unavailable();
            return value;
        } catch (DataAccessException | TransactionException failed) { throw unavailable(); }
    }
    private long insert(String sql,Object... values) {
        GeneratedKeyHolder keys=new GeneratedKeyHolder();
        jdbc.update(connection->{
            PreparedStatement p=connection.prepareStatement(sql,Statement.RETURN_GENERATED_KEYS);
            for(int i=0;i<values.length;i++) p.setObject(i+1,values[i]);
            return p;
        },keys);
        Number n=keys.getKey();
        if(n==null||n.longValue()<=0) throw unavailable();
        return n.longValue();
    }
    private long count(String sql,Object...args) {
        Long result=jdbc.queryForObject(sql,Long.class,args);
        if(result==null||result<0||result>MAX_SAFE) throw unavailable();
        return result;
    }
    private void live(AuthPrincipal current) {
        if(!clock.instant().isBefore(current.sessionExpiresAt())) throw AuthFailure.unauthenticated();
    }
    private static String qty(ResultSet rs,String column) throws SQLException {
        return rs.getBigDecimal(column).setScale(6).toPlainString();
    }
    private static CountResult result(AdjustmentRow row,boolean replayed) {
        return new CountResult(Long.toString(row.id()),Long.toString(row.productId()),
                row.before().setScale(6).toPlainString(),row.after().setScale(6).toPlainString(),
                row.delta().setScale(6).toPlainString(),Long.toString(row.version()),row.at(),replayed);
    }
    private static String hash(String input) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(input.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException error) { throw new IllegalStateException("SHA-256 unavailable",error); }
    }
    private static AuthFailure missing() {return new AuthFailure(404,"NOT_FOUND","Product stock was not found.");}
    private static AuthFailure unavailable() {return new AuthFailure(503,"INVENTORY_STORE_UNAVAILABLE",
            "Inventory is temporarily unavailable.");}
    private static boolean cashier(AuthPrincipal actor) {return "CASHIER".equals(actor.role());}
    private static final RowMapper<AdjustmentRow> ADJUSTMENT_MAPPER=(rs,n)->new AdjustmentRow(
            rs.getLong("id"),rs.getLong("product_id"),rs.getString("request_hash"),
            rs.getBigDecimal("previous_quantity"),rs.getBigDecimal("counted_quantity"),
            rs.getBigDecimal("quantity_delta"),rs.getLong("balance_version"),
            rs.getTimestamp("posted_at").toInstant());
    private record BalanceRow(BigDecimal quantity,long version) { }
    private record Product(boolean fractional,boolean visible) { }
    private record AdjustmentRow(long id,long productId,String hash,BigDecimal before,BigDecimal after,
                                 BigDecimal delta,long version,Instant at) { }
}
