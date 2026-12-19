package com.electromart.salesreturn.repository;

import com.electromart.salesreturn.dto.ReturnDto.*;
import com.electromart.common.exception.ResourceNotFoundException;

import org.springframework.jdbc.core.*;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class ReturnRepository {

    private final JdbcTemplate db;

    private final RowMapper<Entry> mapper =
            new DataClassRowMapper<>(Entry.class);

    public ReturnRepository(JdbcTemplate db) {
        this.db = db;
    }

    public Long customer(long shop, long sale) {

        return db.queryForObject(

                """
                SELECT customer_id
                FROM sales
                WHERE shop_id = ?
                AND id = ?
                """,

                Long.class,
                shop,
                sale
        );
    }

    public void lock(long shop, long sale) {

        var result = db.queryForList(

                """
                SELECT id
                FROM sales
                WHERE shop_id = ?
                AND id = ?
                FOR UPDATE
                """,

                Long.class,
                shop,
                sale
        );

        if (result.isEmpty()) {

            throw new ResourceNotFoundException(
                    "Bill not found"
            );
        }
    }

    public List<Entry> history(
            long shop,
            long sale
    ) {

        return db.query(

                """
                SELECT *
                FROM sale_returns
                WHERE shop_id = ?
                AND sale_id = ?
                ORDER BY id DESC
                """,

                mapper,
                shop,
                sale
        );
    }

    public Optional<Entry> previous(
            long shop,
            UUID key
    ) {

        return db.query(

                """
                SELECT *
                FROM sale_returns
                WHERE shop_id = ?
                AND request_id = ?
                """,

                mapper,
                shop,
                key.toString()

        ).stream().findFirst();
    }

    public long payments(
            long shop,
            long sale
    ) {

        return db.queryForObject(

                """
                SELECT COUNT(*)
                FROM credit_payments
                WHERE shop_id = ?
                AND sale_id = ?
                """,

                Long.class,
                shop,
                sale
        );
    }

    public void save(
            long shop,
            long sale,
            long actor,
            Form form,
            Quote quote,
            Long movement
    ) {

        db.update(

                """
                INSERT INTO sale_returns(
                    shop_id,
                    sale_id,
                    product_id,
                    actor_id,
                    request_id,
                    quantity,
                    amount,
                    gst,
                    adjusted,
                    refund,
                    mode,
                    reason,
                    movement_id
                )
                VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)
                """,

                shop,

                sale,

                form.productId(),

                actor,

                form.requestId().toString(),

                form.quantity(),

                quote.amount(),

                quote.gst(),

                quote.adjusted(),

                quote.refund(),

                form.mode(),

                form.reason().strip(),

                movement
        );
    }
}