package com.electromart.supplierpayment.repository;

import com.electromart.supplierpayment.dto.PayableDto.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import java.math.BigDecimal;
import java.util.*;

@Repository
public class PayableRepository {
    private final JdbcTemplate db;
    public PayableRepository(JdbcTemplate db) { this.db = db; }

    public void open(long shop, long actor, Source src, Open f, String number) {
        db.update("""
            INSERT INTO ap_invoices(shop_id,supplier_id,supplier_name,invoice_no,
                invoice_date,total,prior_paid,source_type,source_id,created_by)
            VALUES(?,?,?,?,?,?,?,?,?,?)
            """, shop,src.supplierId(),src.supplier(),number,f.date(),f.total(),
                f.prior(),src.type(),src.sourceId(),actor);
    }

    public List<Bill> bills(long shop) {
        return db.query("""
            SELECT i.id,i.supplier_id,i.supplier_name,i.invoice_no,i.invoice_date,
                   i.total,i.prior_paid,i.prior_paid+COALESCE(p.received,0) paid
            FROM ap_invoices i LEFT JOIN (
                SELECT shop_id,invoice_id,SUM(amount) received FROM ap_payments
                WHERE shop_id=? GROUP BY shop_id,invoice_id
            ) p ON p.shop_id=i.shop_id AND p.invoice_id=i.id
            WHERE i.shop_id=? ORDER BY i.invoice_date DESC,i.id DESC
            """, (r,n) -> new Bill(r.getLong(1),r.getLong(2),r.getString(3),r.getString(4),
                r.getDate(5).toLocalDate(),r.getBigDecimal(6),r.getBigDecimal(7),
                r.getBigDecimal(8),r.getBigDecimal(6).subtract(r.getBigDecimal(8))),shop,shop);
    }

    private final RowMapper<Receipt> receipt = (r,n) -> new Receipt(
            r.getLong("id"),r.getLong("invoice_id"),r.getLong("actor_id"),
            r.getBigDecimal("amount"),r.getString("mode"),r.getString("reference_no"),
            r.getBigDecimal("balance_after"),r.getTimestamp("paid_at").toLocalDateTime());

    public List<Receipt> history(long shop) {
        return db.query("SELECT * FROM ap_payments WHERE shop_id=? ORDER BY id DESC",receipt,shop);
    }

    public Optional<Receipt> previous(long shop, UUID request) {
        return db.query("SELECT * FROM ap_payments WHERE shop_id=? AND request_id=?",
                receipt,shop,request.toString()).stream().findFirst();
    }

    public Optional<BigDecimal> lock(long shop, long id) {
        return db.query("""
            SELECT total-prior_paid FROM ap_invoices
            WHERE shop_id=? AND id=? FOR UPDATE
            """,(r,n) -> r.getBigDecimal(1),shop,id).stream().findFirst();
    }

    public BigDecimal paid(long shop, long id) {
        return db.queryForObject("""
            SELECT COALESCE(SUM(amount),0) FROM ap_payments
            WHERE shop_id=? AND invoice_id=?
            """, BigDecimal.class,shop,id);
    }

    public void add(long shop, long actor, Pay f, String ref, BigDecimal balance) {
        db.update("""
            INSERT INTO ap_payments(shop_id,invoice_id,actor_id,request_id,
                amount,mode,reference_no,balance_after) VALUES(?,?,?,?,?,?,?,?)
            """,shop,f.invoiceId(),actor,f.requestId().toString(),f.amount(),f.mode(),ref,balance);
    }
}