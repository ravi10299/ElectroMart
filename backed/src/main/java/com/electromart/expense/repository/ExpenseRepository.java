package com.electromart.expense.repository;

import com.electromart.expense.dto.ExpenseDto.*;

import org.springframework.jdbc.core.*;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class ExpenseRepository {

    private final JdbcTemplate db;

    private final RowMapper<Row> mapper =
            new DataClassRowMapper<>(Row.class);

    public ExpenseRepository(JdbcTemplate db) {
        this.db = db;
    }

    public List<Row> list(
            long shop,
            LocalDate start
    ) {

        return db.query(

                """
                SELECT *
                FROM shop_expenses

                WHERE shop_id = ?
                AND spent_on >= ?
                AND spent_on < ?

                ORDER BY spent_on DESC, id DESC
                """,

                mapper,

                shop,

                start,

                start.plusMonths(1)
        );
    }

    public Optional<Row> previous(
            long shop,
            long actor,
            UUID key
    ) {

        db.queryForObject(

                """
                SELECT id
                FROM users

                WHERE shop_id = ?
                AND id = ?

                FOR UPDATE
                """,

                Long.class,
                shop,
                actor
        );

        return db.query(

                """
                SELECT *
                FROM shop_expenses

                WHERE shop_id = ?
                AND request_id = ?
                """,

                mapper,

                shop,

                key.toString()

        ).stream().findFirst();
    }

    public void add(
            long shop,
            long actor,
            Form form
    ) {

        db.update(

                """
                INSERT INTO shop_expenses(
                    shop_id,
                    actor_id,
                    request_id,
                    spent_on,
                    category,
                    amount,
                    mode,
                    note
                )
                VALUES(?,?,?,?,?,?,?,?)
                """,

                shop,

                actor,

                form.requestId().toString(),

                form.spentOn(),

                form.category(),

                form.amount(),

                form.mode(),

                form.note().strip()
        );
    }

    public int cancel(

            long shop,

            long actor,

            long id,

            String reason
    ) {

        return db.update(

                """
                UPDATE shop_expenses

                SET void_by = ?,
                    void_reason = ?,
                    void_at = CURRENT_TIMESTAMP(6)

                WHERE shop_id = ?
                AND id = ?
                AND void_at IS NULL
                """,

                actor,

                reason.strip(),

                shop,

                id
        );
    }
}