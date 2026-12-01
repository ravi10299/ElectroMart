package com.electromart.purchase;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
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
import com.electromart.purchase.PurchaseModels.*;

/**
 * Idempotent stock receipt posting. Never creates a statutory tax invoice, payable
 * or payment, and never infers inventory carrying cost from unit cost.
 */
@Service
public class PurchaseService {
    private static final long MAX_SAFE=9_007_199_254_740_991L;
    private static final BigDecimal MAX_STOCK=new BigDecimal("9999999999999.999999");
    private static final BigDecimal MAX_MONEY=new BigDecimal("999999999999999.9999");
    private static final String SUMMARY_COLUMNS="id,supplier_id,supplier_name,document_reference,"
            +"document_date,total_cost,line_count,posted_at";
    private static final RowMapper<Summary> SUMMARY_MAPPER=(rs,n)->summary(rs);
    private static final RowMapper<Line> LINE_MAPPER=(rs,n)->new Line(
            rs.getString("id"),rs.getString("product_id"),rs.getString("sku_snapshot"),
            rs.getString("product_name_snapshot"),rs.getString("unit_code_snapshot"),
            qty(rs,"quantity"),cost(rs,"unit_cost"),cost(rs,"line_total"));

    private final JdbcTemplate jdbc;
    private final AuthOperations auth;
    private final ObjectMapper json;
    private final Clock clock;
    private final TransactionTemplate transaction;

    public PurchaseService(JdbcTemplate jdbc,AuthOperations auth,ObjectMapper json,Clock clock,
            PlatformTransactionManager manager) {
        this.jdbc=jdbc;this.auth=auth;this.json=json;this.clock=clock;
        transaction=new TransactionTemplate(manager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        transaction.setTimeout(20);
    }

    public Page<Summary> list(AuthPrincipal actor,Query query) {
        return run(actor,false,current->{
            String where=" WHERE shop_id=?";
            List<Object> terms=new ArrayList<>();
            terms.add(current.shopId());
            if(!query.search().isEmpty()) {
                where+=" AND (document_reference LIKE ? ESCAPE '!' OR supplier_name LIKE ? ESCAPE '!')";
                String pattern=com.electromart.catalog.CatalogValidation.like(query.search());
                terms.add(pattern);terms.add(pattern);
            }
            Long count=jdbc.queryForObject("SELECT COUNT(*) FROM goods_receipts"+where,
                    Long.class,terms.toArray());
            if(count==null||count<0||count>MAX_SAFE)throw unavailable();
            terms.add(query.size());terms.add((long)query.page()*query.size());
            List<Summary> values=jdbc.query("SELECT "+SUMMARY_COLUMNS+" FROM goods_receipts"+where+
                    " ORDER BY id DESC LIMIT ? OFFSET ?",SUMMARY_MAPPER,terms.toArray());
            return new Page<>(values,query.page(),query.size(),count);
        });
    }
    public Receipt get(AuthPrincipal actor,long id) {
        return run(actor,false,current->receipt(current.shopId(),id,false));
    }

    public Receipt post(AuthPrincipal actor,ReceiptInput input,String key,String correlation) {
        return run(actor,true,current->{
            String fingerprint=fingerprint(input);
            List<Replay> replays=jdbc.query("SELECT id,request_hash FROM goods_receipts "
                            +"WHERE shop_id=? AND actor_id=? AND request_key=?",
                    (rs,n)->new Replay(rs.getLong("id"),rs.getString("request_hash")),
                    current.shopId(),current.userId(),key);
            if(!replays.isEmpty()) {
                Replay prev=replays.getFirst();
                if(!fingerprint.equals(prev.hash()))throw new AuthFailure(409,"IDEMPOTENCY_CONFLICT",
                        "This request key already belongs to a different goods receipt.");
                return receipt(current.shopId(),prev.id(),true);
            }
            SupplierRecord supplier=supplier(input.supplierId());
            if(!supplier.active())throw new AuthFailure(409,"SUPPLIER_INACTIVE",
                    "Choose an active supplier before receiving goods.");
            List<PreparedLine> lines=new ArrayList<>();
            BigDecimal total=BigDecimal.ZERO.setScale(4);
            for(LineInput line:input.items().stream().sorted(Comparator.comparingLong(LineInput::productId)).toList()) {
                ProductRecord product=product(line.productId());
                if(!product.visible())throw new AuthFailure(409,"PRODUCT_INACTIVE",
                        "A product or its catalogue reference is inactive.");
                if(!product.fractional() && line.quantity().stripTrailingZeros().scale()>0) {
                    throw new AuthFailure(400,"INVALID_QUANTITY","This product must be received in whole base units.");
                }
                // Explicit internal reference amount only: not a GST/statutory payable calculation.
                BigDecimal lineTotal=line.quantity().multiply(line.unitCost()).setScale(4,RoundingMode.HALF_UP);
                if(lineTotal.compareTo(MAX_MONEY)>0)throw tooLarge();
                total=total.add(lineTotal);
                if(total.compareTo(MAX_MONEY)>0)throw tooLarge();
                lines.add(new PreparedLine(line,product,lineTotal));
            }
            Timestamp at=Timestamp.from(clock.instant());
            long receiptId=insert("INSERT INTO goods_receipts (shop_id,supplier_id,supplier_name,"
                            +"document_reference,document_date,actor_id,request_key,request_hash,"
                            +"total_cost,line_count,posted_at) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                    current.shopId(),input.supplierId(),supplier.name(),input.documentReference(),
                    input.documentDate(),current.userId(),key,fingerprint,total,lines.size(),at);
            for(PreparedLine prepared:lines) {
                LineInput line=prepared.input();
                ProductRecord product=prepared.product();
                long lineId=insert("INSERT INTO goods_receipt_lines "
                                +"(receipt_id,product_id,sku_snapshot,product_name_snapshot,unit_code_snapshot,"
                                +"quantity,unit_cost,line_total) VALUES (?,?,?,?,?,?,?,?)",
                        receiptId,line.productId(),product.sku(),product.name(),product.unitCode(),
                        line.quantity(),line.unitCost(),prepared.lineTotal());
                List<Balance> balances=jdbc.query("SELECT quantity,version FROM stock_balances "
                                +"WHERE shop_id=? AND product_id=? FOR UPDATE",
                        (rs,n)->new Balance(rs.getBigDecimal("quantity"),rs.getLong("version")),
                        current.shopId(),line.productId());
                BigDecimal previous=balances.isEmpty()?BigDecimal.ZERO:balances.getFirst().quantity();
                BigDecimal newQuantity=previous.add(line.quantity());
                if(newQuantity.compareTo(MAX_STOCK)>0)throw tooLarge();
                if(balances.isEmpty()) {
                    jdbc.update("INSERT INTO stock_balances (shop_id,product_id,quantity,version,updated_at,updated_by) "
                                    +"VALUES (?,?,?,1,?,?)",current.shopId(),line.productId(),newQuantity,
                            at,current.userId());
                } else {
                    Balance balance=balances.getFirst();
                    if(balance.version()==Long.MAX_VALUE)throw new AuthFailure(409,"VERSION_CONFLICT",
                            "Stock balance version is exhausted; contact an administrator.");
                    int updated=jdbc.update("UPDATE stock_balances SET quantity=?,version=version+1,"
                                    +"updated_at=?,updated_by=? WHERE shop_id=? AND product_id=? AND version=?",
                            newQuantity,at,current.userId(),current.shopId(),line.productId(),balance.version());
                    if(updated!=1)throw unavailable();
                }
                insert("INSERT INTO stock_movements "
                                +"(shop_id,product_id,receipt_line_id,quantity_delta,balance_after,occurred_at) "
                                +"VALUES (?,?,?,?,?,?)",
                        current.shopId(),line.productId(),lineId,line.quantity(),newQuantity,at);
            }
            Map<String,Object> details=new LinkedHashMap<>();
            details.put("supplierId",Long.toString(input.supplierId()));
            details.put("documentReference",input.documentReference());
            details.put("lineCount",lines.size());
            details.put("productIds",lines.stream().map(item->Long.toString(item.input().productId())).toList());
            details.put("totalReferenceCost",total.toPlainString());
            String correlationId=correlation!=null&&correlation.matches("[A-Za-z0-9-]{1,100}")
                    ?correlation:UUID.randomUUID().toString();
            jdbc.update("INSERT INTO audit_logs (shop_id,actor_id,action,outcome,entity_type,entity_id,"
                            +"correlation_id,session_family_id,details,occurred_at) "
                            +"VALUES (?,?,?,'SUCCESS','GOODS_RECEIPTS',?,?,?,?,?)",
                    current.shopId(),current.userId(),"GOODS_RECEIPT_POSTED",receiptId,
                    correlationId,current.sessionId(),json.writeValueAsString(details),at);
            return receipt(current.shopId(),receiptId,false);
        });
    }

    private SupplierRecord supplier(long id) {
        List<SupplierRecord> rows=jdbc.query("SELECT name,active FROM suppliers WHERE id=?",
                (rs,n)->new SupplierRecord(rs.getString("name"),rs.getBoolean("active")),id);
        if(rows.isEmpty())throw new AuthFailure(404,"NOT_FOUND","Supplier was not found.");
        if(rows.size()!=1)throw unavailable();
        return rows.getFirst();
    }
    private ProductRecord product(long id) {
        List<ProductRecord> rows=jdbc.query("SELECT p.sku,p.name,u.code,u.fractional,"
                        +"(p.active=TRUE AND c.active=TRUE AND u.active=TRUE AND t.active=TRUE "
                        +"AND (b.id IS NULL OR b.active=TRUE)) AS visible "
                        +"FROM products p JOIN categories c ON c.id=p.category_id "
                        +"LEFT JOIN brands b ON b.id=p.brand_id "
                        +"JOIN units u ON u.id=p.base_unit_id JOIN tax_rates t ON t.id=p.tax_rate_id "
                        +"WHERE p.id=?",
                (rs,n)->new ProductRecord(rs.getString("sku"),rs.getString("name"),
                        rs.getString("code"),rs.getBoolean("fractional"),rs.getBoolean("visible")),id);
        if(rows.isEmpty())throw new AuthFailure(404,"NOT_FOUND","A product was not found.");
        if(rows.size()!=1)throw unavailable();
        return rows.getFirst();
    }
    private Receipt receipt(long shopId,long id,boolean replayed) {
        List<Summary> values=jdbc.query("SELECT "+SUMMARY_COLUMNS+
                " FROM goods_receipts WHERE shop_id=? AND id=?",SUMMARY_MAPPER,shopId,id);
        if(values.isEmpty())throw new AuthFailure(404,"NOT_FOUND","Goods receipt was not found.");
        if(values.size()!=1)throw unavailable();
        List<Line> lines=jdbc.query("SELECT id,product_id,sku_snapshot,product_name_snapshot,"
                        +"unit_code_snapshot,quantity,unit_cost,line_total "
                        +"FROM goods_receipt_lines WHERE receipt_id=? ORDER BY id",LINE_MAPPER,id);
        if(lines.size()!=values.getFirst().lineCount())throw unavailable();
        return new Receipt(values.getFirst(),lines,replayed);
    }

    private <T> T run(AuthPrincipal actor,boolean write,Function<AuthPrincipal,T> work) {
        try {
            T answer=transaction.execute(status->{
                if(actor==null)throw AuthFailure.unauthenticated();
                AuthPrincipal current=auth.authenticate(actor.userId(),actor.sessionId(),
                        actor.shopId(),actor.securityVersion());
                if(current.mustChangePassword())throw new AuthFailure(403,"PASSWORD_CHANGE_REQUIRED",
                        "Change your password before opening purchases.");
                String permission=write?"purchases:post":"purchases:read";
                if(!current.permissions().contains(permission)
                        ||!current.permissions().contains("costs:read")
                        ||!Set.of("ADMIN","MANAGER").contains(current.role())) {
                    throw new AuthFailure(403,"FORBIDDEN","Purchasing is restricted to authorised purchasing staff.");
                }
                List<Long> fence=jdbc.queryForList("SELECT id FROM catalog_write_lock WHERE id=1 FOR "
                        +(write?"UPDATE":"SHARE"),Long.class);
                if(fence.size()!=1)throw unavailable();
                live(current);
                T value=work.apply(current);
                live(current);
                return value;
            });
            if(answer==null)throw unavailable();
            return answer;
        } catch(DuplicateKeyException collision) {
            throw new AuthFailure(409,"DUPLICATE_REFERENCE",
                    "This supplier document reference has already been received.");
        } catch(DataAccessException | TransactionException failure) { throw unavailable(); }
    }
    private static String fingerprint(ReceiptInput input) {
        StringBuilder payload=new StringBuilder();
        payload.append(input.supplierId()).append('#').append(input.documentReference().length())
                .append(':').append(input.documentReference()).append('#').append(input.documentDate());
        input.items().stream().sorted(Comparator.comparingLong(LineInput::productId)).forEach(row->{
            payload.append('#').append(row.productId()).append(':').append(row.quantity().toPlainString())
                    .append(':').append(row.unitCost().toPlainString());
        });
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(payload.toString().getBytes(StandardCharsets.UTF_8))); }
        catch(NoSuchAlgorithmException error) {throw new IllegalStateException("SHA-256 unavailable",error);}
    }
    private long insert(String sql,Object... values) {
        GeneratedKeyHolder keys=new GeneratedKeyHolder();
        jdbc.update(connection->{
            PreparedStatement statement=connection.prepareStatement(sql,Statement.RETURN_GENERATED_KEYS);
            for(int i=0;i<values.length;i++)statement.setObject(i+1,values[i]);
            return statement;
        },keys);
        Number id=keys.getKey();
        if(id==null||id.longValue()<=0)throw unavailable();
        return id.longValue();
    }
    private void live(AuthPrincipal current) {
        if(!clock.instant().isBefore(current.sessionExpiresAt()))throw AuthFailure.unauthenticated();
    }
    private static String qty(ResultSet rs,String column) throws SQLException {
        return rs.getBigDecimal(column).setScale(6).toPlainString();
    }
    private static String cost(ResultSet rs,String column) throws SQLException {
        return rs.getBigDecimal(column).setScale(4).toPlainString();
    }
    private static Summary summary(ResultSet rs) throws SQLException {
        return new Summary(rs.getString("id"),rs.getString("supplier_id"),rs.getString("supplier_name"),
                rs.getString("document_reference"),rs.getDate("document_date").toLocalDate(),
                cost(rs,"total_cost"),rs.getInt("line_count"),rs.getTimestamp("posted_at").toInstant());
    }
    private static AuthFailure tooLarge() {
        return new AuthFailure(400,"AMOUNT_TOO_LARGE","The receipt quantity or reference amount is too large.");
    }
    private static AuthFailure unavailable() {
        return new AuthFailure(503,"PURCHASE_STORE_UNAVAILABLE","Goods receiving is temporarily unavailable.");
    }
    private record SupplierRecord(String name,boolean active) { }
    private record ProductRecord(String sku,String name,String unitCode,boolean fractional,boolean visible) { }
    private record PreparedLine(LineInput input,ProductRecord product,BigDecimal lineTotal) { }
    private record Balance(BigDecimal quantity,long version) { }
    private record Replay(long id,String hash) { }
}
