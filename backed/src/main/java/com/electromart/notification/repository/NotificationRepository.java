package com.electromart.notification.repository;

import com.electromart.notification.dto.NotificationDto.Item;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class NotificationRepository {

    private final JdbcTemplate db;

    public NotificationRepository(JdbcTemplate db) {
        this.db = db;
    }

    public List<Item> stock(
            long shop,
            long user
    ) {

        return db.query("""
            SELECT
                p.id,
                p.name,
                p.sku,
                p.unit,
                p.low_stock_limit,

                COALESCE(s.quantity,0) qty,

                n.version_key,

                (
                    SELECT COALESCE(MAX(m.id),0)
                    FROM stock_movements m
                    WHERE m.shop_id=p.shop_id
                    AND m.product_id=p.id
                ) movement

            FROM products p

            LEFT JOIN inventory_stock s
                ON s.shop_id=p.shop_id
                AND s.product_id=p.id

            LEFT JOIN notification_reads n
                ON n.shop_id=p.shop_id
                AND n.user_id=?
                AND n.item_key=CONCAT('P',p.id)

            WHERE p.shop_id=?

            AND p.active=true

            AND COALESCE(s.quantity,0)
                <=p.low_stock_limit

            ORDER BY qty,p.id
            """,

                (r, i) -> {

                    var qty = r.getBigDecimal("qty");

                    var limit = r.getBigDecimal(
                            "low_stock_limit"
                    );

                    String key =
                            "P"
                                    + r.getLong("id")
                                    + ":"
                                    + r.getLong("movement")
                                    + ":"
                                    + qty.stripTrailingZeros()
                                    .toPlainString()
                                    + ":"
                                    + limit.stripTrailingZeros()
                                    .toPlainString();

                    return new Item(

                            key,

                            qty.signum() <= 0
                                    ? "OUT"
                                    : "LOW",

                            r.getString("name"),

                            r.getString("sku"),

                            qty,

                            r.getString("unit"),

                            limit,

                            null,

                            key.equals(
                                    r.getString("version_key")
                            )
                    );
                },

                user,
                shop
        );
    }

    public List<Item> dues(
            long shop,
            long user
    ) {

        return db.query("""
            SELECT
                b.sale_id,
                b.created_at,
                b.due,
                c.name,
                n.version_key

            FROM credit_bills b

            JOIN customers c
                ON c.shop_id=b.shop_id
                AND c.id=b.customer_id

            LEFT JOIN notification_reads n
                ON n.shop_id=b.shop_id
                AND n.user_id=?
                AND n.item_key=CONCAT('B',b.sale_id)

            WHERE b.shop_id=?
            AND b.due>0

            ORDER BY b.created_at,b.sale_id
            """,

                (r, i) -> {

                    long id = r.getLong("sale_id");

                    var due = r.getBigDecimal("due");

                    String key =
                            "B"
                                    + id
                                    + ":"
                                    + due.stripTrailingZeros()
                                    .toPlainString();

                    return new Item(

                            key,

                            "DUE",

                            r.getString("name"),

                            "POS-" + id,

                            due,

                            null,

                            null,

                            r.getDate("created_at")
                                    .toLocalDate(),

                            key.equals(
                                    r.getString("version_key")
                            )
                    );
                },

                user,
                shop
        );
    }

    public void mark(
            long shop,
            long user,
            String key
    ) {

        String item = key.substring(
                0,
                key.indexOf(':')
        );

        db.update("""
            INSERT INTO notification_reads(
                shop_id,
                user_id,
                item_key,
                version_key
            )

            VALUES(?,?,?,?)

            ON DUPLICATE KEY UPDATE

                version_key=?,

                read_at=CURRENT_TIMESTAMP(6)
            """,

                shop,
                user,
                item,
                key,
                key
        );
    }
}