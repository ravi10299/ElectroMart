package com.electromart.supplierpayment.repository;

import com.electromart.supplierpayment.dto.PayableDto.Source;
import com.electromart.supplierpayment.dto.PayableDto.Open;
import com.electromart.common.exception.ConflictException;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.util.*;

@Repository
public class InvoiceSourceRepository {
    private final JdbcTemplate db;
    public InvoiceSourceRepository(JdbcTemplate db) { this.db = db; }

    private List<String> columns(String table) {
        return db.queryForList("""
            SELECT LOWER(column_name) FROM information_schema.columns
            WHERE table_schema=DATABASE() AND table_name=?
            """, String.class, table);
    }

    private String pick(List<String> cols, String... names) {
        for (String n : names) if (cols.contains(n)) return n;
        return "NULL";
    }

    public List<Source> list(long shop) {
        return fetch(shop, null);
    }

    public Source resolve(long shop, Open form) {
        return fetch(shop, form).stream()
                .filter(s -> s.type().equals(form.type())
                        && Objects.equals(s.sourceId(), form.sourceId())
                        && s.supplierId() == form.supplierId())
                .findFirst().orElseThrow(() -> new ConflictException("Source unavailable. Refresh."));
    }

    private List<Source> fetch(long shop, Open form) {
        var result = new ArrayList<Source>();
        var names = new LinkedHashMap<Long,String>();
        var s = columns("suppliers");
        String name = pick(s,"name","supplier_name","company_name","business_name");
        if (s.containsAll(List.of("id","shop_id")) && !name.equals("NULL")) {
            String filter = form == null ? " ORDER BY 2" : " AND id=?";
            Object[] args = form == null ? new Object[]{shop} : new Object[]{shop,form.supplierId()};
            db.query("SELECT id," + name + " FROM suppliers WHERE shop_id=?" + filter,
                    (RowCallbackHandler) r -> {
                        String label = r.getString(2);
                        if (label != null && !label.isBlank()) names.put(r.getLong(1), label);
                    }, args);
        }

        String table = "purchases";
        var cols = columns(table);
        var required = List.of("id","shop_id","supplier_id");
        if (!cols.containsAll(required)) {
            table = "goods_receipts";
            cols = columns(table);
        }

        if (cols.containsAll(required)) {
            String type = table.equals("purchases") ? "PURCHASE" : "RECEIPT";
            String number = pick(cols,"supplier_invoice","supplier_invoice_no","supplier_invoice_number","invoice_number",
                    "invoice_no","bill_number","document_reference");
            if (form != null && "MANUAL".equals(form.type())) {
                if ("PURCHASE".equals(type) && !number.equals("NULL")) {
                    var existing = db.queryForList(
                            "SELECT id FROM purchases WHERE shop_id=? AND supplier_id=? AND UPPER(TRIM("
                                    + number + "))=? LIMIT 1", Long.class, shop, form.supplierId(),
                            form.number().strip().toUpperCase(Locale.ROOT));
                    if (!existing.isEmpty())
                        throw new ConflictException("Invoice exists in Purchases. Check it before registering.");
                }
                String vendor = names.get(form.supplierId());
                if (vendor != null)
                    result.add(new Source("MANUAL",null,form.supplierId(),vendor,null,null,null,null));
                return result;
            }
            String date = pick(cols,"invoice_date","purchase_date","document_date");
            String total = pick(cols,"grand_total","invoice_total","total_amount","net_amount","total");
            String paid = pick(cols,"paid_amount","amount_paid","paid_total");
            String due = pick(cols,"due_amount","balance_due","outstanding_amount");
            if (paid.equals("NULL") && !total.equals("NULL") && !due.equals("NULL"))
                paid = total + "-" + due;
            String payState = pick(cols,"payment_status","status");
            if (!payState.equals("NULL"))
                paid = "CASE WHEN UPPER("+payState+") IN ('PAID','FULLY_PAID','SETTLED')"
                        + " THEN " + total + " ELSE " + paid + " END";
            String label = pick(cols,"supplier_name");
            String state = cols.contains("status")
                    ? " AND UPPER(p.status) IN ('POSTED','RECEIVED','COMPLETED','CONFIRMED','FINALIZED','PAID','FULLY_PAID','SETTLED','PARTIAL','PARTIALLY_PAID','UNPAID')" : "";
            String filter = form == null ? "" : " AND p.id=? AND p.supplier_id=?";
            Object[] args = form == null ? new Object[]{shop,type}
                    : new Object[]{shop,form.sourceId(),form.supplierId(),type};
            String sql = "SELECT id,supplier_id," + label + "," + number + "," + date
                    + "," + total + "," + paid + " FROM " + table + " p WHERE shop_id=?"
                    + " AND supplier_id IS NOT NULL" + state + filter
                    + " AND NOT EXISTS (SELECT 1 FROM ap_invoices a WHERE a.shop_id=p.shop_id"
                    + " AND a.source_type=? AND a.source_id=p.id) ORDER BY id DESC";
            result.addAll(db.query(sql, (r,n) -> {
                long vendor = r.getLong(2);
                String vendorName = names.getOrDefault(vendor, r.getString(3));
                var day = r.getDate(5);
                return new Source(type, r.getLong(1), vendor,
                        vendorName == null ? "Supplier #" + vendor : vendorName,
                        r.getString(4), day == null ? null : day.toLocalDate(),
                        r.getBigDecimal(6), r.getBigDecimal(7));
            }, args));
        }
        names.forEach((id,label) -> result.add(
                new Source("MANUAL",null,id,label,null,null,null,null)));
        return result;
    }
}