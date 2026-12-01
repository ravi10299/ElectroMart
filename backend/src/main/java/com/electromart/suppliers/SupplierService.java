package com.electromart.suppliers;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.ArrayList;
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
import com.electromart.catalog.CatalogValidation;
import com.electromart.suppliers.SupplierModels.*;

/** Scoped directory. Supplier records cannot change stock, prices or payables. */
@Service
public final class SupplierService {
    private static final long MAX_SAFE=9_007_199_254_740_991L;
    private static final String COLUMNS="id,name,phone,gstin,address,active,version";
    private static final RowMapper<Supplier> MAPPER=(rs,n)->new Supplier(
        rs.getString("id"),rs.getString("name"),rs.getString("phone"),rs.getString("gstin"),
        rs.getString("address"),rs.getBoolean("active"),rs.getString("version"));
    private final JdbcTemplate jdbc;
    private final AuthOperations auth;
    private final ObjectMapper json;
    private final Clock clock;
    private final TransactionTemplate tx;

    public SupplierService(JdbcTemplate jdbc,AuthOperations auth,ObjectMapper json,
            Clock clock,PlatformTransactionManager manager) {
        this.jdbc=jdbc;this.auth=auth;this.json=json;this.clock=clock;
        tx=new TransactionTemplate(manager);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        tx.setTimeout(15);
    }
    public Page list(AuthPrincipal actor,Query query) {
        return run(actor,false,current->{
            StringBuilder where=new StringBuilder(" WHERE shop_id=?");
            List<Object> args=new ArrayList<>();
            args.add(current.shopId());
            if(query.active()!=null) {where.append(" AND active=?");args.add(query.active());}
            if(!query.search().isEmpty()) {
                where.append(" AND (name LIKE ? ESCAPE '!' OR phone LIKE ? ESCAPE '!' OR gstin LIKE ? ESCAPE '!')");
                String pattern=CatalogValidation.like(query.search());
                args.add(pattern);args.add(pattern);args.add(pattern);
            }
            long total=count("SELECT COUNT(*) FROM suppliers"+where,args.toArray());
            args.add(query.size());args.add((long)query.page()*query.size());
            List<Supplier> rows=jdbc.query("SELECT "+COLUMNS+" FROM suppliers"+where+
                " ORDER BY id DESC LIMIT ? OFFSET ?",MAPPER,args.toArray());
            return new Page(rows,query.page(),query.size(),total);
        });
    }
    public Supplier get(AuthPrincipal actor,long id) {
        return run(actor,false,current->require(current.shopId(),id));
    }
    public Supplier create(AuthPrincipal actor,Input input,String correlation) {
        return run(actor,true,current->{
            long id=insert("INSERT INTO suppliers (shop_id,name,phone,gstin,address,active,version,"
                    +"created_at,updated_at,created_by,updated_by) VALUES (?,?,?,?,?,TRUE,0,?,?,?,?)",
                    current.shopId(),input.name(),input.phone(),input.gstin(),input.address(),
                    now(),now(),current.userId(),current.userId());
            Supplier after=require(current.shopId(),id);
            audit(current,"SUPPLIER_CREATE",after,null,correlation);
            return after;
        });
    }
    public Supplier update(AuthPrincipal actor,long id,long expected,Input input,String correlation) {
        return run(actor,true,current->{
            Supplier before=require(current.shopId(),id);
            version(before.version(),expected);
            if(!before.active())throw inactive();
            int changed=jdbc.update("UPDATE suppliers SET name=?,phone=?,gstin=?,address=?,"
                +"version=version+1,updated_at=?,updated_by=? WHERE shop_id=? AND id=? AND version=?",
                input.name(),input.phone(),input.gstin(),input.address(),
                now(),current.userId(),current.shopId(),id,expected);
            if(changed!=1)throw unavailable();
            Supplier after=require(current.shopId(),id);
            audit(current,"SUPPLIER_UPDATE",after,before,correlation);
            return after;
        });
    }
    public Supplier deactivate(AuthPrincipal actor,long id,long expected,String correlation) {
        return run(actor,true,current->{
            Supplier before=require(current.shopId(),id);
            version(before.version(),expected);
            if(!before.active())return before;
            int changed=jdbc.update("UPDATE suppliers SET active=FALSE,version=version+1,"
                    +"updated_at=?,updated_by=? WHERE shop_id=? AND id=? AND version=?",
                    now(),current.userId(),current.shopId(),id,expected);
            if(changed!=1)throw unavailable();
            Supplier after=require(current.shopId(),id);
            audit(current,"SUPPLIER_DEACTIVATE",after,before,correlation);
            return after;
        });
    }
    private Supplier require(long shopId,long id) {
        List<Supplier> rows=jdbc.query("SELECT "+COLUMNS+" FROM suppliers WHERE shop_id=? AND id=?",
            MAPPER,shopId,id);
        if(rows.isEmpty())throw new AuthFailure(404,"NOT_FOUND","The supplier was not found.");
        if(rows.size()!=1)throw unavailable();
        return rows.getFirst();
    }
    private <T>T run(AuthPrincipal actor,boolean write,Function<AuthPrincipal,T> body) {
        try {
            T value=tx.execute(status->{
                if(actor==null)throw AuthFailure.unauthenticated();
                AuthPrincipal current=auth.authenticate(actor.userId(),actor.sessionId(),
                        actor.shopId(),actor.securityVersion());
                if(current.mustChangePassword())throw new AuthFailure(403,"PASSWORD_CHANGE_REQUIRED",
                    "Change your password before using suppliers.");
                if(!Set.of("ADMIN","MANAGER").contains(current.role())
                    ||!current.permissions().contains(write?"suppliers:write":"suppliers:read")) {
                    throw new AuthFailure(403,"FORBIDDEN","Supplier access is not permitted.");
                }
                List<Long> fence=jdbc.queryForList("SELECT id FROM catalog_write_lock WHERE id=1 FOR "
                    +(write?"UPDATE":"SHARE"),Long.class);
                if(fence.size()!=1)throw unavailable();
                live(current);
                T result=body.apply(current);
                live(current);
                return result;
            });
            if(value==null)throw unavailable();
            return value;
        } catch(DuplicateKeyException failure) {
            throw new AuthFailure(409,"DUPLICATE_SUPPLIER",
                "The supplier name or GSTIN is already allocated, including inactive records.");
        } catch(DataAccessException | TransactionException failure) {throw unavailable();}
    }
    private void audit(AuthPrincipal actor,String action,Supplier after,Supplier before,String correlation) {
        Map<String,Object> details=new LinkedHashMap<>();
        details.put("supplierId",after.id());
        details.put("beforeVersion",before==null?null:before.version());
        details.put("afterVersion",after.version());
        details.put("beforeActive",before==null?null:before.active());
        details.put("afterActive",after.active());
        // Do not duplicate supplier contacts, addresses or tax IDs in the audit JSON.
        String id=correlation!=null&&correlation.matches("[A-Za-z0-9-]{1,100}")?
            correlation:UUID.randomUUID().toString();
        jdbc.update("INSERT INTO audit_logs (shop_id,actor_id,action,outcome,entity_type,entity_id,"
                +"correlation_id,session_family_id,details,occurred_at) "
                +"VALUES (?,?,?,'SUCCESS','SUPPLIERS',?,?,?,?,?)",
                actor.shopId(),actor.userId(),action,Long.parseLong(after.id()),id,
                actor.sessionId(),json.writeValueAsString(details),now());
    }
    private long insert(String sql,Object...values) {
        GeneratedKeyHolder keys=new GeneratedKeyHolder();
        jdbc.update(connection->{
            PreparedStatement p=connection.prepareStatement(sql,Statement.RETURN_GENERATED_KEYS);
            for(int i=0;i<values.length;i++)p.setObject(i+1,values[i]);
            return p;
        },keys);
        Number key=keys.getKey();
        if(key==null||key.longValue()<=0)throw unavailable();
        return key.longValue();
    }
    private long count(String sql,Object...args) {
        Long count=jdbc.queryForObject(sql,Long.class,args);
        if(count==null||count<0||count>MAX_SAFE)throw unavailable();
        return count;
    }
    private void version(String actual,long expected) {
        if(Long.parseLong(actual)!=expected||expected==Long.MAX_VALUE)
            throw new AuthFailure(409,"VERSION_CONFLICT","This supplier changed. Reload before saving.");
    }
    private void live(AuthPrincipal principal) {
        if(!clock.instant().isBefore(principal.sessionExpiresAt()))throw AuthFailure.unauthenticated();
    }
    private Timestamp now() {return Timestamp.from(clock.instant());}
    private static AuthFailure inactive() {
        return new AuthFailure(409,"RESOURCE_INACTIVE","An inactive supplier cannot be edited.");
    }
    private static AuthFailure unavailable() {
        return new AuthFailure(503,"SUPPLIER_STORE_UNAVAILABLE","Suppliers are temporarily unavailable.");
    }
}
