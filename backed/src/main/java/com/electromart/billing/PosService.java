package com.electromart.billing;

import com.electromart.billing.Pos.*;

import com.electromart.common.exception.*;

import com.electromart.credit.repository.CreditRepository;

import com.electromart.inventory.entity.StockMovement.MovementType;
import com.electromart.inventory.service.InventoryPostingService;

import com.electromart.product.entity.Product;

import com.electromart.security.service.CurrentUserAccessService;

import com.electromart.user.entity.AppUser;
import com.electromart.user.enums.Role;

import jakarta.persistence.EntityManager;

import org.springframework.jdbc.core.JdbcTemplate;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

import static java.math.RoundingMode.HALF_UP;

@Service
@Transactional(readOnly = true)
public class PosService {

    private final JdbcTemplate db;

    private final CurrentUserAccessService access;

    private final InventoryPostingService stock;

    private final EntityManager em;

    private final ObjectMapper json;

    private final CreditRepository credit;

    public PosService(
            JdbcTemplate db,
            CurrentUserAccessService access,
            InventoryPostingService stock,
            EntityManager em,
            ObjectMapper json,
            CreditRepository credit
    ) {

        this.db = db;
        this.access = access;
        this.stock = stock;
        this.em = em;
        this.json = json;
        this.credit = credit;
    }

    private AppUser user(Jwt jwt) {

        AppUser user = access.requireActiveUser(jwt);

        if (!Set.of(
                Role.SHOP_ADMIN,
                Role.MANAGER,
                Role.CASHIER
        ).contains(user.getRole())) {

            throw new AccessDeniedException(
                    "Billing access denied"
            );
        }

        return user;
    }

    private static final String PRODUCTS = """
            SELECT
                p.id,
                p.name,
                p.sku,
                p.unit,
                p.retail_price,
                s.quantity,
                p.gst_rate

            FROM products p

            JOIN inventory_stock s
                ON p.shop_id = s.shop_id
                AND p.id = s.product_id

            WHERE p.shop_id = ?
            AND p.active = true
            AND s.quantity > 0
            """;

    public List<ProductRow> products(
            Jwt jwt,
            String search
    ) {

        long shop = user(jwt).getShop().getId();

        String term = search.strip();

        if (term.length() > 120) {

            throw new BadRequestException(
                    "Search too long"
            );
        }

        return db.query(

                PRODUCTS + """
                        AND (
                            LOCATE(LOWER(?),LOWER(p.name)) > 0
                            OR LOCATE(LOWER(?),LOWER(p.sku)) > 0
                        )

                        ORDER BY p.name, p.id
                        LIMIT 20
                        """,

                (rs, rowNum) -> new ProductRow(
                        rs.getLong(1),
                        rs.getString(2),
                        rs.getString(3),
                        rs.getString(4),
                        rs.getBigDecimal(5),
                        rs.getBigDecimal(6)
                ),

                shop,
                term,
                term
        );
    }

    public Preview preview(
            Jwt jwt,
            Cart cart
    ) {

        return calculate(
                user(jwt),
                cart,
                false
        );
    }

    private Preview calculate(
            AppUser user,
            Cart cart,
            boolean lock
    ) {

        long shop = user.getShop().getId();

        if (cart.mode() == Mode.CREDIT) {

            if (user.getRole() == Role.CASHIER) {

                throw new AccessDeniedException(
                        "Manager required for credit"
                );
            }

            if (cart.customerId() == null) {

                throw new BadRequestException(
                        "Select a customer for credit"
                );
            }
        }

        String suffix = lock ? " FOR UPDATE" : "";

        String buyer = "Walk-in";

        if (cart.customerId() != null) {

            buyer = db.query(

                            """
                            SELECT name
                            FROM customers

                            WHERE shop_id = ?
                            AND id = ?
                            AND active = true
                            """ + suffix,

                            (rs, rowNum) -> rs.getString(1),

                            shop,
                            cart.customerId()
                    )
                    .stream()
                    .findFirst()
                    .orElseThrow(
                            () -> new BadRequestException(
                                    "Select an active customer"
                            )
                    );
        }

        var items = new TreeMap<Long, Item>();

        for (Item item : cart.items()) {

            if (items.put(item.productId(), item) != null) {

                throw new BadRequestException(
                        "Merge duplicate products"
                );
            }

            if (
                    user.getRole() == Role.CASHIER
                            && item.discount().signum() != 0
            ) {

                throw new AccessDeniedException(
                        "Manager approval required for discounts"
                );
            }
        }

        var lines = new ArrayList<Line>();

        BigDecimal gross = BigDecimal.ZERO;

        BigDecimal discount = BigDecimal.ZERO;

        BigDecimal gst = BigDecimal.ZERO;

        for (Item item : items.values()) {

            Line line = db.query(

                            PRODUCTS + " AND p.id = ?" + suffix,

                            (rs, rowNum) -> {

                                BigDecimal quantity = item.quantity();

                                String unit = rs.getString(4);

                                if (
                                        !Set.of("METER", "KG").contains(unit)
                                                && quantity.stripTrailingZeros()
                                                .scale() > 0
                                ) {

                                    throw new BadRequestException(
                                            "Whole quantity required for " + unit
                                    );
                                }

                                if (
                                        quantity.compareTo(
                                                rs.getBigDecimal(6)
                                        ) > 0
                                ) {

                                    throw new ConflictException(
                                            "Insufficient stock for "
                                                    + rs.getString(2)
                                    );
                                }

                                BigDecimal price = rs.getBigDecimal(5);

                                BigDecimal rate = rs.getBigDecimal(7);

                                BigDecimal net = price
                                        .multiply(quantity)
                                        .setScale(2, HALF_UP)
                                        .subtract(item.discount());

                                if (
                                        net.signum() <= 0
                                                || rate.signum() < 0
                                ) {

                                    throw new BadRequestException(
                                            "Check product price, tax and discount"
                                    );
                                }

                                BigDecimal tax = net
                                        .multiply(rate)
                                        .divide(
                                                BigDecimal.valueOf(100)
                                                        .add(rate),
                                                2,
                                                HALF_UP
                                        );

                                return new Line(

                                        item.productId(),

                                        rs.getString(2),

                                        rs.getString(3),

                                        unit,

                                        price,

                                        quantity,

                                        item.discount(),

                                        rate,

                                        tax,

                                        net
                                );
                            },

                            shop,
                            item.productId()

                    ).stream()
                    .findFirst()
                    .orElseThrow(
                            () -> new ConflictException(
                                    "Product inactive or out of stock"
                            )
                    );

            lines.add(line);

            gross = gross
                    .add(line.total())
                    .add(line.discount());

            discount = discount.add(line.discount());

            gst = gst.add(line.gst());
        }

        Bill bill = new Bill(

                user.getShop().getShopName(),

                buyer,

                cart.mode(),

                lines,

                gross,

                discount,

                gst,

                gross.subtract(discount)
        );

        if (cart.mode() == Mode.CREDIT) {

            BigDecimal availableCredit = credit.available(
                    shop,
                    cart.customerId()
            );

            if (bill.total().compareTo(availableCredit) > 0) {

                throw new ConflictException(
                        "Insufficient available credit"
                );
            }
        }

        return new Preview(

                hash(
                        List.of(
                                shop,
                                user.getId(),
                                cart,
                                bill
                        )
                ),

                bill
        );
    }

    @Transactional(
            isolation = Isolation.READ_COMMITTED
    )
    public Receipt checkout(
            Jwt jwt,
            Payment pay
    ) {

        AppUser user = user(jwt);

        long shop = user.getShop().getId();

        String key = pay.requestId().toString();

        String signature = hash(
                List.of(user.getId(), pay)
        );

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
                user.getId()
        );

        var previous = db.query(

                """
                SELECT
                    id,
                    created_at,
                    request_hash,
                    bill_json

                FROM sales

                WHERE shop_id = ?
                AND request_id = ?
                """,

                (rs, rowNum) -> {

                    if (!signature.equals(rs.getString(3))) {

                        throw new ConflictException(
                                "Request ID already used for another bill"
                        );
                    }

                    return new Receipt(

                            rs.getLong(1),

                            rs.getTimestamp(2)
                                    .toLocalDateTime(),

                            json.readValue(
                                    rs.getString(4),
                                    Bill.class
                            )
                    );
                },

                shop,
                key
        );

        if (!previous.isEmpty()) {
            return previous.getFirst();
        }

        Preview fresh = calculate(
                user,
                pay.cart(),
                true
        );

        if (!fresh.quoteId().equals(pay.quoteId())) {

            throw new ConflictException(
                    "Bill changed. Preview again."
            );
        }

        Bill bill = fresh.bill();

        db.update(

                """
                INSERT INTO sales(
                    shop_id,
                    created_by,
                    customer_id,
                    request_id,
                    request_hash,
                    payment_mode,
                    grand_total,
                    gst_amount,
                    bill_json
                )
                VALUES(?,?,?,?,?,?,?,?,?)
                """,

                shop,

                user.getId(),

                pay.cart().customerId(),

                key,

                signature,

                bill.mode().name(),

                bill.total(),

                bill.gst(),

                json.writeValueAsString(bill)
        );

        Receipt receipt = db.queryForObject(

                """
                SELECT id, created_at
                FROM sales
                WHERE shop_id = ?
                AND request_id = ?
                """,

                (rs, rowNum) -> new Receipt(

                        rs.getLong(1),

                        rs.getTimestamp(2)
                                .toLocalDateTime(),

                        bill
                ),

                shop,
                key
        );

        for (Line line : bill.lines()) {

            Product product = em.getReference(
                    Product.class,
                    line.productId()
            );

            var movement = stock.postAdjustment(

                    user,

                    product,

                    MovementType.ADJUSTMENT_OUT,

                    line.quantity(),

                    "POS sale #" + receipt.id(),

                    UUID.randomUUID().toString()
            );

            em.flush();

            if (
                    movement.getQuantityChange()
                            .compareTo(line.quantity().negate()) != 0
            ) {

                throw new ConflictException(
                        "Stock movement mismatch"
                );
            }

            db.update(

                    """
                    INSERT INTO sale_items(
                        shop_id,
                        sale_id,
                        product_id,
                        movement_id,
                        quantity,
                        unit_price,
                        discount,
                        gst_rate,
                        gst_amount,
                        line_total, cost_at_sale
                    )
                    VALUES(?,?,?,?,?,?,?,?,?,?, (SELECT p.purchase_price FROM products p WHERE p.shop_id = ? AND p.id = ?))
                    """,

                    shop,

                    receipt.id(),

                    line.productId(),

                    movement.getId(),

                    line.quantity(),

                    line.price(),

                    line.discount(),

                    line.rate(),

                    line.gst(),

                    line.total(), shop, line.productId()
            );
        }

        return receipt;
    }

    private String hash(Object data) {

        try {

            byte[] bytes = MessageDigest
                    .getInstance("SHA-256")
                    .digest(
                            json.writeValueAsBytes(data)
                    );

            return HexFormat.of().formatHex(bytes);

        } catch (NoSuchAlgorithmException exception) {

            throw new IllegalStateException(exception);
        }
    }
}
