package com.electromart.dashboard.repository;

import com.electromart.dashboard.dto.DashboardDto.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Repository
public class DashboardRepository {

    private final JdbcTemplate db;

    public DashboardRepository(JdbcTemplate db) {
        this.db = db;
    }

    public record Day(
            LocalDate date,
            BigDecimal sales,
            BigDecimal gst,
            BigDecimal expenses
    ) {}

    public List<Day> days(
            long shop,
            LocalDate from,
            LocalDate end
    ) {
        return db.query("""
            SELECT
                d,
                SUM(net),
                SUM(tax),
                SUM(spent)
            FROM (
                SELECT
                    CAST(created_at AS DATE) d,
                    grand_total net,
                    gst_amount tax,
                    0 spent
                FROM sales
                WHERE shop_id=?
                AND created_at>=?
                AND created_at<?

                UNION ALL

                SELECT
                    CAST(created_at AS DATE),
                    -amount,
                    -gst,
                    0
                FROM sale_returns
                WHERE shop_id=?
                AND created_at>=?
                AND created_at<?

                UNION ALL

                SELECT
                    spent_on,
                    0,
                    0,
                    amount
                FROM shop_expenses
                WHERE shop_id=?
                AND spent_on>=?
                AND spent_on<?
                AND void_at IS NULL
            ) x
            GROUP BY d
            ORDER BY d
            """,
                (r, n) -> new Day(
                        r.getDate(1).toLocalDate(),
                        r.getBigDecimal(2),
                        r.getBigDecimal(3),
                        r.getBigDecimal(4)
                ),
                shop, from, end,
                shop, from, end,
                shop, from, end
        );
    }

    public Counts counts(long shop) {

        boolean known = !db.queryForList("""
            SELECT column_name
            FROM information_schema.columns
            WHERE table_schema=DATABASE()
            AND table_name=?
            AND column_name='shop_id'
            """,
                String.class,
                "suppliers"
        ).isEmpty();

        Long suppliers = known
                ? db.queryForObject(
                "SELECT COUNT(*) FROM suppliers WHERE shop_id=?",
                Long.class,
                shop
        )
                : null;

        return db.queryForObject("""
            SELECT
                (
                    SELECT COUNT(*)
                    FROM products
                    WHERE shop_id=?
                ),
                (
                    SELECT COUNT(*)
                    FROM customers
                    WHERE shop_id=?
                ),
                COALESCE(SUM(due),0),
                COUNT(*)
            FROM credit_bills
            WHERE shop_id=?
            AND due>0
            """,
                (r, n) -> new Counts(
                        r.getLong(1),
                        r.getLong(2),
                        suppliers,
                        r.getBigDecimal(3),
                        r.getLong(4)
                ),
                shop, shop, shop
        );
    }

    public List<Mode> modes(
            long shop,
            LocalDate from,
            LocalDate end
    ) {
        return db.query("""
            SELECT
                payment_mode,
                SUM(grand_total)
            FROM sales
            WHERE shop_id=?
            AND created_at>=?
            AND created_at<?
            GROUP BY payment_mode
            HAVING SUM(grand_total)>0
            ORDER BY SUM(grand_total) DESC,
                     payment_mode
            """,
                (r, n) -> new Mode(
                        r.getString(1),
                        r.getBigDecimal(2)
                ),
                shop, from, end
        );
    }

    public List<Bill> recent(
            long shop,
            LocalDate end
    ) {
        return db.query("""
            SELECT
                id,
                created_at,
                payment_mode,
                grand_total
            FROM sales
            WHERE shop_id=?
            AND created_at<?
            ORDER BY created_at DESC, id DESC
            LIMIT 5
            """,
                (r, n) -> new Bill(
                        r.getLong(1),
                        r.getTimestamp(2).toLocalDateTime(),
                        r.getString(3),
                        r.getBigDecimal(4)
                ),
                shop, end
        );
    }

    public List<Alert> low(long shop) {
        return db.query("""
            SELECT
                p.name,
                p.unit,
                COALESCE(s.quantity,0),
                COUNT(*) OVER()
            FROM products p

            LEFT JOIN inventory_stock s
                ON s.shop_id=p.shop_id
                AND s.product_id=p.id

            WHERE p.shop_id=?
            AND p.active=true
            AND COALESCE(s.quantity,0)<=p.low_stock_limit

            ORDER BY COALESCE(s.quantity,0),p.id
            LIMIT 5
            """,
                (r, n) -> new Alert(
                        r.getString(1),
                        r.getString(2),
                        r.getBigDecimal(3),
                        r.getLong(4)
                ),
                shop
        );
    }
}