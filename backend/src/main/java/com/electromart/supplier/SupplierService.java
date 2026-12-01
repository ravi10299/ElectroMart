package com.electromart.supplier;

import java.sql.PreparedStatement;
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
import com.electromart.catalog.CatalogValidation;
import com.electromart.supplier.SupplierModels.*;

/** Suppliers are never deleted: existing receipts keep their original snapshot. */
@Service
public class SupplierService {
    private static final long MAX_SAFE=9_007_199_254_740_991L;
    private static final String COLUMNS="id,name,phone,gstin,address,active,version";
    private static final RowMapper<Supplier> MAPPER=(rs,n)->new Supplier(rs.getString("id"),rs.getString("name"),
            rs.getString("phone"),rs.getString("gstin"),rs.getString("address"),
            rs.getBoolean("active"),rs.getString("version"));
    private final JdbcTemplate jdbc;
    private final AuthOperations auth;
    private final ObjectMapper json;
    private final Clock clock;
    private final TransactionTemplate transaction;

    public SupplierService(JdbcTemplate jdbc,AuthOperations auth,ObjectMapper json,Clock clock,
            PlatformTransactionManager manager) {
        this.jdbc=jdbc;this.auth=auth;this.json=json;this.clock=clock;
        transaction=new TransactionTemplate(manager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        transaction.setTimeout(15);
    }

    public Page<Supplier> list(AuthPrincipal actor,Query query) {
        return run(actor,false,current->{
            StringBuilder where=new StringBuilder(" WHERE 1=1");
            List<Object> args=new ArrayList<>();
            if(query.active()!=null) {where.append(" AND active=?");args.add(query.active());}
            if(!query.search().isEmpty()) {
                where.append(" AND (name LIKE ? ESCAPE '!' OR phone LIKE ? ESCAPE '!' OR gstin LIKE ? ESCAPE '!')");
                String like=CatalogValidation.like(query.search());
                args.add(like);args.add(like);args.add(like);
            }
            Long count=jdbc.queryForObject("SELECT COUNT(*) FROM suppliers"+where,Long.class,args.toArray());
            if(count==null||count<0||count>MAX_SAFE)throw unavailable();
            args.add(query.size()); args.add((long)query.page()*query.size());
            List<Supplier> rows=jdbc.query("SELECT "+COLUMNS+" FROM suppliers"+where+
                    " ORDER BY id DESC LIMIT ? OFFSET ?",MAPPER,args.toArray());
            return new Page<>(rows,query.page(),query.size(),count);
        });
    }
    public Supplier get(AuthPrincipal actor,long id) {
        return run(actor,false,current->require(id));
    }
    public Supplier create(AuthPrincipal actor,SupplierInput input,String correlation) {
        return run(actor,true,current->{
            long id=insert("INSERT INTO suppliers (name,phone,gstin,address,active,version,"
                            + "created_at,updated_at,created_by,updated_by) VALUES (?,?,?,?,TRUE,0,?,?,?,?)",
                    input.name(),input.phone(),input.gstin(),input.address(),
                    now(),now(),current.userId(),current.userId());
            Supplier after=require(id);
            audit(current,"SUPPLIER_CREATED",id,null,after,correlation);
            return after;
        });
    }
    public Supplier update(AuthPrincipal actor,long id,long expected,SupplierInput input,String correlation) {
        return run(actor,true,current->{
            Supplier before=require(id);
            version(before,expected);
            if(!before.active())throw inactive();
            jdbc.update("UPDATE suppliers SET name=?,phone=?,gstin=?,address=?,version=version+1,"
                            + "updated_at=?,updated_by=? WHERE id=?",
                    input.name(),input.phone(),input.gstin(),input.address(),now(),current.userId(),id);
            Supplier after=require(id);
            audit(current,"SUPPLIER_UPDATED",id,before,after,correlation);
            return after;
        });
    }
    public Supplier deactivate(AuthPrincipal actor,long id,long expected,String correlation) {
        return run(actor,true,current->{
            Supplier before=require(id);
            version(before,expected);
            if(!before.active())return before;
            jdbc.update("UPDATE suppliers SET active=FALSE,version=version+1,updated_at=?,updated_by=? WHERE id=?",
                    now(),current.userId(),id);
            Supplier after=require(id);
            audit(current,"SUPPLIER_DEACTIVATED",id,before,after,correlation);
            return after;
        });
    }

    private Supplier require(long id) {
        List<Supplier> rows=jdbc.query("SELECT "+COLUMNS+" FROM suppliers WHERE id=?",MAPPER,id);
        if(rows.isEmpty())throw new AuthFailure(404,"NOT_FOUND","Supplier was not found.");
        if(rows.size()!=1)throw unavailable();
        return rows.getFirst();
    }

    private <T> T run(AuthPrincipal actor,boolean write,Function<AuthPrincipal,T> work) {
        try {
            T result=transaction.execute(status->{
                if(actor==null)throw AuthFailure.unauthenticated();
                AuthPrincipal current=auth.authenticate(actor.userId(),actor.sessionId(),actor.shopId(),actor.securityVersion());
                if(current.mustChangePassword())throw new AuthFailure(403,"PASSWORD_CHANGE_REQUIRED",
                        "Change your password before opening suppliers.");
                if(!current.permissions().contains(write?"suppliers:write":"suppliers:read")
                        || !Set.of("ADMIN","MANAGER").contains(current.role())) {
                    throw new AuthFailure(403,"FORBIDDEN","Supplier access is not permitted.");
                }
                List<Long> lock=jdbc.queryForList("SELECT id FROM catalog_write_lock WHERE id=1 FOR "
                        +(write?"UPDATE":"SHARE"),Long.class);
                if(lock.size()!=1)throw unavailable();
                live(current);
                T value=work.apply(current);
                live(current);
                return value;
            });
            if(result==null)throw unavailable();
            return result;
        } catch(DuplicateKeyException duplicate) {
            throw new AuthFailure(409,"DUPLICATE_GSTIN","This supplier GSTIN is already registered, including inactive suppliers.");
        } catch(DataAccessException | TransactionException failure) {throw unavailable();}
    }
    private void audit(AuthPrincipal actor,String action,long id,Supplier before,Supplier after,String correlation) {
        Map<String,Object> details=new LinkedHashMap<>();
        details.put("before",before);details.put("after",after);
        String correlationId=correlation!=null&&correlation.matches("[A-Za-z0-9-]{1,100}")
                ?correlation:UUID.randomUUID().toString();
        jdbc.update("INSERT INTO audit_logs (shop_id,actor_id,action,outcome,entity_type,entity_id,"
                        +"correlation_id,session_family_id,details,occurred_at) "
                        +"VALUES (?,?,?,'SUCCESS','SUPPLIERS',?,?,?,?,?)",
                actor.shopId(),actor.userId(),action,id,correlationId,actor.sessionId(),
                json.writeValueAsString(details),now());
    }
    private long insert(String sql,Object... values) {
        GeneratedKeyHolder keys=new GeneratedKeyHolder();
        jdbc.update(connection->{
            PreparedStatement statement=connection.prepareStatement(sql,Statement.RETURN_GENERATED_KEYS);
            for(int i=0;i<values.length;i++)statement.setObject(i+1,values[i]);
            return statement;
        },keys);
        Number key=keys.getKey();
        if(key==null||key.longValue()<=0)throw unavailable();
        return key.longValue();
    }
    private void live(AuthPrincipal current) {
        if(!clock.instant().isBefore(current.sessionExpiresAt()))throw AuthFailure.unauthenticated();
    }
    private Timestamp now() {return Timestamp.from(clock.instant());}
    private static void version(Supplier supplier,long expected) {
        long actual=Long.parseLong(supplier.version());
        if(actual!=expected||actual==Long.MAX_VALUE)throw new AuthFailure(409,"VERSION_CONFLICT",
                "Supplier changed. Reload it before saving.");
    }
    private static AuthFailure inactive() {
        return new AuthFailure(409,"RESOURCE_INACTIVE","An inactive supplier cannot be edited.");
    }
    private static AuthFailure unavailable() {
        return new AuthFailure(503,"SUPPLIER_STORE_UNAVAILABLE","Supplier records are temporarily unavailable.");
    }
}
