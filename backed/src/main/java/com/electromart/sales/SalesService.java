package com.electromart.sales;

import com.electromart.billing.Pos;
import com.electromart.common.exception.BadRequestException;
import com.electromart.common.exception.ResourceNotFoundException;
import com.electromart.security.service.CurrentUserAccessService;
import com.electromart.user.enums.Role;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Service
@Transactional(
        readOnly = true,
        isolation = Isolation.REPEATABLE_READ
)
public class SalesService {

    private final NamedParameterJdbcTemplate db;

    private final CurrentUserAccessService access;

    private final ObjectMapper json;

    public SalesService(
            NamedParameterJdbcTemplate db,
            CurrentUserAccessService access,
            ObjectMapper json
    ) {
        this.db = db;
        this.access = access;
        this.json = json;
    }

    public record Row(
            long id,
            LocalDateTime createdAt,
            String customer,
            String mode,
            BigDecimal gst,
            BigDecimal total
    ) {}

    public record Totals(
            long count,
            BigDecimal total,
            BigDecimal gst,
            BigDecimal cash,
            BigDecimal upi,
            BigDecimal card
    ) {}

    public record Page(
            List<Row> rows,
            Totals totals,
            int page,
            long pages
    ) {}

    private static final String CUSTOMER =
            "JSON_UNQUOTE(JSON_EXTRACT(s.bill_json, '$.customer'))";

    private String scope(
            Jwt jwt,
            Map<String, Object> params
    ) {

        var user = access.requireActiveUser(jwt);

        params.put("shop", user.getShop().getId());

        String sql = " FROM sales s WHERE s.shop_id = :shop";

        if (user.getRole() == Role.CASHIER) {

            params.put("actor", user.getId());

            return sql + " AND s.created_by = :actor";
        }

        if (!Set.of(
                Role.SHOP_ADMIN,
                Role.MANAGER,
                Role.ACCOUNTANT
        ).contains(user.getRole())) {

            throw new AccessDeniedException(
                    "Sales access denied"
            );
        }

        return sql;
    }

    public Page list(
            Jwt jwt,
            String search,
            LocalDate from,
            LocalDate to,
            Pos.Mode mode,
            int page,
            int size
    ) {

        Map<String, Object> params = new HashMap<>();

        String where = scope(jwt, params);

        String term = search.trim();

        if (page < 0 ||
                size < 1 ||
                size > 100 ||
                term.length() > 120) {

            throw new BadRequestException(
                    "Invalid page, size or search"
            );
        }

        if (from != null &&
                to != null &&
                from.isAfter(to)) {

            throw new BadRequestException(
                    "From date must be on or before To date"
            );
        }

        if (from != null) {

            where += " AND s.created_at >= :start";

            params.put(
                    "start",
                    from.atStartOfDay()
            );
        }

        if (to != null &&
                to.isBefore(LocalDate.of(9999, 12, 31))) {

            where += " AND s.created_at < :endDate";

            params.put(
                    "endDate",
                    to.plusDays(1).atStartOfDay()
            );
        }

        if (mode != null) {

            where += " AND s.payment_mode = :mode";

            params.put("mode", mode.name());
        }

        if (!term.isEmpty()) {

            where += " AND (CONCAT('POS-', s.id) = UPPER(:q)"
                    + " OR CONCAT('', s.id) = :q"
                    + " OR LOCATE(LOWER(:q), LOWER("
                    + CUSTOMER
                    + ")) > 0)";

            params.put("q", term);
        }

        Totals totals = db.queryForObject(
                """
                SELECT
                    COUNT(*),
                    COALESCE(SUM(grand_total), 0),
                    COALESCE(SUM(gst_amount), 0),

                    COALESCE(
                        SUM(
                            CASE
                                WHEN payment_mode = 'CASH'
                                THEN grand_total
                                ELSE 0
                            END
                        ), 0
                    ),

                    COALESCE(
                        SUM(
                            CASE
                                WHEN payment_mode = 'UPI'
                                THEN grand_total
                                ELSE 0
                            END
                        ), 0
                    ),

                    COALESCE(
                        SUM(
                            CASE
                                WHEN payment_mode = 'CARD'
                                THEN grand_total
                                ELSE 0
                            END
                        ), 0
                    )
                """ + where,

                params,

                (rs, rowNum) -> new Totals(
                        rs.getLong(1),
                        rs.getBigDecimal(2),
                        rs.getBigDecimal(3),
                        rs.getBigDecimal(4),
                        rs.getBigDecimal(5),
                        rs.getBigDecimal(6)
                )
        );

        long pages = (totals.count() + size - 1) / size;

        int current = (int) Math.min(
                page,
                Math.max(0, pages - 1)
        );

        params.put("size", size);
        params.put("offset", (long) current * size);

        String sql =
                "SELECT s.id, s.created_at, "
                        + CUSTOMER
                        + ", s.payment_mode, s.gst_amount, s.grand_total"
                        + where
                        + " ORDER BY s.created_at DESC, s.id DESC"
                        + " LIMIT :size OFFSET :offset";

        List<Row> rows = db.query(
                sql,

                params,

                (rs, rowNum) -> new Row(
                        rs.getLong(1),
                        rs.getObject(2, LocalDateTime.class),
                        rs.getString(3),
                        rs.getString(4),
                        rs.getBigDecimal(5),
                        rs.getBigDecimal(6)
                )
        );

        return new Page(
                rows,
                totals,
                current,
                pages
        );
    }

    public Pos.Receipt receipt(
            Jwt jwt,
            long id
    ) {

        Map<String, Object> params = new HashMap<>();

        String where = scope(jwt, params)
                + " AND s.id = :id";

        params.put("id", id);

        String sql =
                "SELECT s.id, s.created_at, s.bill_json"
                        + where;

        return db.query(
                        sql,

                        params,

                        (rs, rowNum) -> new Pos.Receipt(
                                rs.getLong(1),
                                rs.getObject(
                                        2,
                                        LocalDateTime.class
                                ),
                                json.readValue(
                                        rs.getString(3),
                                        Pos.Bill.class
                                )
                        )
                )
                .stream()
                .findFirst()
                .orElseThrow(
                        () -> new ResourceNotFoundException(
                                "Bill not found"
                        )
                );
    }
}