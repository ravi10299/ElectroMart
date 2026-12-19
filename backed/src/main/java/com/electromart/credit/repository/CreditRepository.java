package com.electromart.credit.repository;

import com.electromart.common.exception.ResourceNotFoundException;
import com.electromart.credit.dto.CreditDto.*;

import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

@Repository
public class CreditRepository {

    private final JdbcTemplate db;

    public CreditRepository(JdbcTemplate db) {
        this.db = db;
    }

    public BigDecimal available(long shop, long id) {

        return db.queryForObject(
                """
                SELECT
                    c.credit_limit - COALESCE(SUM(b.due), 0)

                FROM customers c

                LEFT JOIN credit_bills b
                    ON b.shop_id = c.shop_id
                    AND b.customer_id = c.id

                WHERE c.shop_id = ?
                AND c.id = ?

                GROUP BY c.id, c.credit_limit
                """,

                BigDecimal.class,
                shop,
                id
        );
    }

    private static final String ACCOUNTS = """
            SELECT
                c.id,
                c.name,
                c.phone,
                c.credit_limit,
                SUM(b.due) AS due

            FROM customers c

            JOIN credit_bills b
                ON b.shop_id = c.shop_id
                AND b.customer_id = c.id

            WHERE c.shop_id = ?
            """;

    private static final String GROUP_BY =
            " GROUP BY c.id,c.name,c.phone,c.credit_limit";

    public List<Account> search(
            long shop,
            String term,
            int page
    ) {

        String sql = ACCOUNTS + """
                AND (
                    LOCATE(LOWER(?), LOWER(c.name)) > 0
                    OR LOCATE(?, c.phone) > 0
                )
                """
                + GROUP_BY
                + " ORDER BY due DESC, c.id"
                + " LIMIT 11 OFFSET ?";

        return db.query(
                sql,

                new DataClassRowMapper<>(Account.class),

                shop,
                term,
                term,
                page * 10L
        );
    }

    public Ledger ledger(long shop, long id) {

        Account account = db.query(

                        ACCOUNTS
                                + " AND c.id = ?"
                                + GROUP_BY,

                        new DataClassRowMapper<>(Account.class),

                        shop,
                        id
                )
                .stream()
                .findFirst()
                .orElseThrow(
                        () -> new ResourceNotFoundException(
                                "Credit account not found"
                        )
                );

        List<Bill> bills = db.query(

                """
                SELECT
                    sale_id,
                    created_at,
                    total,
                    paid,
                    due

                FROM credit_bills

                WHERE shop_id = ?
                AND customer_id = ?

                ORDER BY sale_id DESC
                """,

                new DataClassRowMapper<>(Bill.class),

                shop,
                id
        );

        List<Entry> payments = db.query(

                """
                SELECT p.*

                FROM credit_payments p

                JOIN sales s
                    ON s.shop_id = p.shop_id
                    AND s.id = p.sale_id

                WHERE p.shop_id = ?
                AND s.customer_id = ?

                ORDER BY p.id DESC
                """,

                new DataClassRowMapper<>(Entry.class),

                shop,
                id
        );

        return new Ledger(
                account,
                bills,
                payments
        );
    }

    public void lock(
            long shop,
            long actor,
            long customer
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

        List<Long> customers = db.queryForList(

                """
                SELECT id
                FROM customers
                WHERE shop_id = ?
                AND id = ?
                FOR UPDATE
                """,

                Long.class,
                shop,
                customer
        );

        if (customers.isEmpty()) {

            throw new ResourceNotFoundException(
                    "Customer not found"
            );
        }
    }

    public BigDecimal due(
            long shop,
            long customer,
            long sale
    ) {

        return db.queryForList(

                        """
                        SELECT due

                        FROM credit_bills

                        WHERE shop_id = ?
                        AND customer_id = ?
                        AND sale_id = ?
                        """,

                        BigDecimal.class,

                        shop,
                        customer,
                        sale
                )
                .stream()
                .findFirst()
                .orElseThrow(
                        () -> new ResourceNotFoundException(
                                "Credit bill not found"
                        )
                );
    }

    public Optional<Entry> previous(
            long shop,
            String key
    ) {

        return db.query(

                        """
                        SELECT *
                        FROM credit_payments
                        WHERE shop_id = ?
                        AND request_id = ?
                        """,

                        new DataClassRowMapper<>(Entry.class),

                        shop,
                        key
                )
                .stream()
                .findFirst();
    }

    public void save(
            long shop,
            long actor,
            Payment payment
    ) {

        db.update(

                """
                INSERT INTO credit_payments(
                    shop_id,
                    sale_id,
                    collected_by,
                    request_id,
                    amount,
                    mode
                )
                VALUES(?,?,?,?,?,?)
                """,

                shop,

                payment.saleId(),

                actor,

                payment.requestId().toString(),

                payment.amount(),

                payment.mode()
        );
    }
}