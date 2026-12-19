package com.electromart.report.repository;

import com.electromart.report.dto.ReportDto.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.*;

@Repository
public class ReportRepository {

    private final JdbcTemplate db;

    public ReportRepository(JdbcTemplate db) {
        this.db = db;
    }

    private Sheet query(
            String title,
            String labels,
            String sql,
            Object... args
    ) {

        var columns = List.of(labels.split(","));

        var rows = db.query(

                sql,

                (rs, rowNum) -> {

                    List<Object> row = new ArrayList<>();

                    for (int i = 1; i <= columns.size(); i++) {

                        Object value = rs.getObject(i);

                        row.add(
                                value instanceof Number
                                        ? value
                                        : Objects.toString(value, "")
                        );
                    }

                    return row;
                },

                args
        );

        return new Sheet(
                title,
                columns,
                rows
        );
    }

    public Sheet sales(
            long shop,
            LocalDate from,
            LocalDate end,
            boolean monthly
    ) {

        return query(

                monthly ? "Monthly sales" : "Daily sales",

                "Period,Bills,Billed INR,Returned INR,Net INR,Net GST INR,Ex GST INR",

                """
                SELECT
                    period_key,
                    SUM(bills),
                    SUM(billed),
                    SUM(back_amt),
                    SUM(billed - back_amt),
                    SUM(tax),
                    SUM(billed - back_amt - tax)

                FROM (

                    SELECT

                        LEFT(
                            CAST(created_at AS CHAR(26)),
                            ?
                        ) AS period_key,

                        1 AS bills,

                        grand_total AS billed,

                        0 AS back_amt,

                        gst_amount AS tax

                    FROM sales

                    WHERE shop_id = ?

                    AND created_at >= ?

                    AND created_at < ?

                    UNION ALL

                    SELECT

                        LEFT(
                            CAST(created_at AS CHAR(26)),
                            ?
                        ),

                        0,

                        0,

                        amount,

                        -gst

                    FROM sale_returns

                    WHERE shop_id = ?

                    AND created_at >= ?

                    AND created_at < ?

                ) t

                GROUP BY period_key

                ORDER BY period_key
                """,

                monthly ? 7 : 10,

                shop,

                from,

                end,

                monthly ? 7 : 10,

                shop,

                from,

                end
        );
    }

    public Sheet expenses(
            long shop,
            LocalDate from,
            LocalDate end
    ) {

        return query(

                "Expenses",

                "Date,Category,Mode,Amount INR,Note",

                """
                SELECT

                    spent_on,

                    category,

                    mode,

                    amount,

                    note

                FROM shop_expenses

                WHERE shop_id = ?

                AND spent_on >= ?

                AND spent_on < ?

                AND void_at IS NULL

                ORDER BY spent_on DESC, id DESC
                """,

                shop,
                from,
                end
        );
    }

    public Sheet returns(
            long shop,
            LocalDate from,
            LocalDate end
    ) {

        return query(

                "Returns",

                "Date,Return,Bill,SKU,Qty,Return INR,Credit INR,Refund INR,Restocked",

                """
                SELECT

                    CAST(r.created_at AS DATE),

                    CONCAT('RET-', r.id),

                    CONCAT('POS-', r.sale_id),

                    p.sku,

                    r.quantity,

                    r.amount,

                    r.adjusted,

                    r.refund,

                    CASE
                        WHEN r.movement_id IS NULL
                        THEN 'No'
                        ELSE 'Yes'
                    END

                FROM sale_returns r

                JOIN products p

                    ON p.shop_id = r.shop_id

                    AND p.id = r.product_id

                WHERE r.shop_id = ?

                AND r.created_at >= ?

                AND r.created_at < ?

                ORDER BY r.created_at DESC, r.id DESC
                """,

                shop,
                from,
                end
        );
    }

    public Sheet top(
            long shop,
            LocalDate from,
            LocalDate end
    ) {

        return query(

                "Top 10 by net sales",

                "SKU,Product,Unit,Net qty,Net INR",

                """
                SELECT

                    p.sku,

                    p.name,

                    p.unit,

                    SUM(x.qty),

                    SUM(x.amt)

                FROM (

                    SELECT

                        i.product_id,

                        i.quantity AS qty,

                        i.line_total AS amt

                    FROM sale_items i

                    JOIN sales s

                        ON s.shop_id = i.shop_id

                        AND s.id = i.sale_id

                    WHERE s.shop_id = ?

                    AND s.created_at >= ?

                    AND s.created_at < ?

                    UNION ALL

                    SELECT

                        product_id,

                        -quantity,

                        -amount

                    FROM sale_returns

                    WHERE shop_id = ?

                    AND created_at >= ?

                    AND created_at < ?

                ) x

                JOIN products p

                    ON p.shop_id = ?

                    AND p.id = x.product_id

                GROUP BY

                    p.id,
                    p.sku,
                    p.name,
                    p.unit

                HAVING SUM(x.amt) > 0

                ORDER BY SUM(x.amt) DESC, p.id

                LIMIT 10
                """,

                shop,
                from,
                end,

                shop,
                from,
                end,

                shop
        );
    }

    public Cost cost(
            long shop,
            LocalDate from,
            LocalDate end
    ) {

        return db.queryForObject(

                """
                SELECT

                    ROUND(
                        COALESCE(
                            SUM(
                                x.qty *
                                COALESCE(
                                    i.cost_at_sale,
                                    p.purchase_price
                                )
                            ),
                            0
                        ),
                        2
                    ),

                    COUNT(
                        CASE
                            WHEN i.cost_at_sale IS NULL
                            THEN 1
                        END
                    )

                FROM (

                    SELECT

                        l.sale_id,

                        l.product_id,

                        l.quantity AS qty

                    FROM sale_items l

                    JOIN sales s

                        ON s.shop_id = l.shop_id

                        AND s.id = l.sale_id

                    WHERE s.shop_id = ?

                    AND s.created_at >= ?

                    AND s.created_at < ?

                    UNION ALL

                    SELECT

                        sale_id,

                        product_id,

                        -quantity

                    FROM sale_returns

                    WHERE shop_id = ?

                    AND created_at >= ?

                    AND created_at < ?

                    AND movement_id IS NOT NULL

                ) x

                JOIN sale_items i

                    ON i.shop_id = ?

                    AND i.sale_id = x.sale_id

                    AND i.product_id = x.product_id

                JOIN products p

                    ON p.shop_id = i.shop_id

                    AND p.id = i.product_id
                """,

                (rs, rowNum) -> new Cost(

                        rs.getBigDecimal(1),

                        rs.getLong(2)
                ),

                shop,
                from,
                end,

                shop,
                from,
                end,

                shop
        );
    }

    public Sheet dues(long shop) {

        return query(

                "Outstanding - current",

                "Customer,Phone,Open bills,Due INR",

                """
                SELECT

                    c.name,

                    c.phone,

                    COUNT(*),

                    SUM(b.due)

                FROM credit_bills b

                JOIN customers c

                    ON c.shop_id = b.shop_id

                    AND c.id = b.customer_id

                WHERE b.shop_id = ?

                AND b.due > 0

                GROUP BY

                    c.id,
                    c.name,
                    c.phone

                ORDER BY SUM(b.due) DESC, c.id
                """,

                shop
        );
    }

    public Sheet stock(long shop) {

        return query(

                "Low stock - current",

                "SKU,Product,Unit,Available,Limit,Status",

                """
                SELECT

                    p.sku,

                    p.name,

                    p.unit,

                    COALESCE(s.quantity, 0),

                    p.low_stock_limit,

                    CASE

                        WHEN COALESCE(s.quantity, 0) <= 0

                        THEN 'Out'

                        ELSE 'Low'

                    END

                FROM products p

                LEFT JOIN inventory_stock s

                    ON s.shop_id = p.shop_id

                    AND s.product_id = p.id

                WHERE p.shop_id = ?

                AND p.active = true

                AND COALESCE(s.quantity, 0)
                    <= p.low_stock_limit

                ORDER BY

                    COALESCE(s.quantity, 0),

                    p.id
                """,

                shop
        );
    }

    private List<String> columns(String table) {

        return db.queryForList(

                """
                SELECT LOWER(column_name)

                FROM information_schema.columns

                WHERE table_schema = DATABASE()

                AND table_name = ?
                """,

                String.class,

                table
        );
    }

    private String pick(
            List<String> columns,
            String... names
    ) {

        return Arrays.stream(names)

                .filter(columns::contains)

                .findFirst()

                .orElse(null);
    }

    public Sheet purchases(
            long shop,
            LocalDate from,
            LocalDate end
    ) {

        var columns = columns("purchases");

        String date = pick(

                columns,

                "purchase_date",

                "invoice_date",

                "purchased_at",

                "created_at"
        );

        String total = pick(

                columns,

                "grand_total",

                "total_amount",

                "net_amount",

                "invoice_total"
        );

        if (
                date != null
                        && total != null
                        && columns.containsAll(
                        List.of("id", "shop_id")
                )
        ) {

            String status = columns.contains("status")

                    ? "status"

                    : "'Recorded'";

            String sql =

                    "SELECT CAST(" + date + " AS DATE),"

                            + " id,"

                            + status + ","

                            + total

                            + " FROM purchases"

                            + " WHERE shop_id = ?"

                            + " AND " + date + " >= ?"

                            + " AND " + date + " < ?"

                            + " ORDER BY id DESC";

            return query(

                    "Purchases - all statuses",

                    "Date,Purchase,Status,Invoice INR",

                    sql,

                    shop,

                    from,

                    end
            );
        }

        var movements = columns("stock_movements");

        if (!movements.containsAll(

                List.of(

                        "shop_id",

                        "product_id",

                        "quantity_change",

                        "movement_type",

                        "created_at"
                )
        )) {

            return new Sheet(

                    "Purchases",

                    List.of("Setup"),

                    List.of(
                            List.of(
                                    "Purchase columns not recognized. Check purchases and stock_movements."
                            )
                    )
            );
        }

        return query(

                "Purchases - stock received",

                "Date,SKU,Product,Qty,Unit,Est. cost INR",

                """
                SELECT

                    CAST(m.created_at AS DATE),

                    p.sku,

                    p.name,

                    m.quantity_change,

                    p.unit,

                    ROUND(
                        m.quantity_change * p.purchase_price,
                        2
                    )

                FROM stock_movements m

                JOIN products p

                    ON p.shop_id = m.shop_id

                    AND p.id = m.product_id

                WHERE m.shop_id = ?

                AND m.movement_type = 'PURCHASE_IN'

                AND m.created_at >= ?

                AND m.created_at < ?

                ORDER BY m.created_at DESC
                """,

                shop,

                from,

                end
        );
    }
}