package com.electromart.salesreturn.service;

import com.electromart.billing.Pos;

import com.electromart.common.exception.*;

import com.electromart.credit.repository.CreditRepository;

import com.electromart.inventory.entity.StockMovement.MovementType;
import com.electromart.inventory.service.InventoryPostingService;

import com.electromart.product.entity.Product;

import com.electromart.sales.SalesService;

import com.electromart.salesreturn.dto.ReturnDto.*;
import com.electromart.salesreturn.repository.ReturnRepository;

import com.electromart.security.service.CurrentUserAccessService;

import com.electromart.user.entity.AppUser;
import com.electromart.user.enums.Role;

import jakarta.persistence.EntityManager;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.*;

import java.math.BigDecimal;
import java.util.Set;
import java.util.UUID;

import static java.math.RoundingMode.HALF_UP;

@Service
@Transactional(
        readOnly = true,
        isolation = Isolation.REPEATABLE_READ
)
public class ReturnService {

    private final CurrentUserAccessService access;

    private final SalesService sales;

    private final ReturnRepository repo;

    private final CreditRepository credit;

    private final InventoryPostingService stock;

    private final EntityManager em;

    public ReturnService(
            CurrentUserAccessService access,
            SalesService sales,
            ReturnRepository repo,
            CreditRepository credit,
            InventoryPostingService stock,
            EntityManager em
    ) {

        this.access = access;
        this.sales = sales;
        this.repo = repo;
        this.credit = credit;
        this.stock = stock;
        this.em = em;
    }

    private AppUser user(Jwt jwt) {

        AppUser user = access.requireActiveUser(jwt);

        if (
                user.getRole() != Role.SHOP_ADMIN
                        && user.getRole() != Role.MANAGER
        ) {

            throw new AccessDeniedException(
                    "Manager required"
            );
        }

        return user;
    }

    public Detail detail(
            Jwt jwt,
            long id
    ) {

        long shop = user(jwt).getShop().getId();

        return new Detail(
                sales.receipt(jwt, id),
                repo.history(shop, id)
        );
    }

    public Quote preview(
            Jwt jwt,
            long id,
            Form form
    ) {

        long shop = user(jwt).getShop().getId();

        return calculate(
                shop,
                detail(jwt, id),
                form
        );
    }

    private Quote calculate(
            long shop,
            Detail detail,
            Form form
    ) {

        var bill = detail.receipt().bill();

        long id = detail.receipt().id();

        var line = bill.lines()
                .stream()
                .filter(item ->
                        item.productId() == form.productId()
                )
                .findFirst()
                .orElseThrow(
                        () -> new BadRequestException(
                                "Product not on bill"
                        )
                );

        if (
                !Set.of("METER", "KG").contains(line.unit())
                        && form.quantity()
                        .stripTrailingZeros()
                        .scale() > 0
        ) {

            throw new BadRequestException(
                    "Whole quantity required"
            );
        }

        BigDecimal quantity = form.quantity();

        BigDecimal paidBack = BigDecimal.ZERO;

        BigDecimal taxBack = BigDecimal.ZERO;

        for (Entry entry : detail.history()) {

            if (entry.productId() != line.productId()) {
                continue;
            }

            quantity = quantity.add(
                    entry.quantity()
            );

            paidBack = paidBack.add(
                    entry.amount()
            );

            taxBack = taxBack.add(
                    entry.gst()
            );
        }

        if (quantity.compareTo(line.quantity()) > 0) {

            throw new ConflictException(
                    "Return exceeds remaining quantity"
            );
        }

        BigDecimal amount = line.total()

                .multiply(quantity)

                .divide(
                        line.quantity(),
                        2,
                        HALF_UP
                )

                .subtract(paidBack);

        BigDecimal gst = line.gst()

                .multiply(quantity)

                .divide(
                        line.quantity(),
                        2,
                        HALF_UP
                )

                .subtract(taxBack);

        if (
                amount.signum() <= 0
                        || gst.signum() < 0
                        || gst.compareTo(amount) > 0
        ) {

            throw new BadRequestException(
                    "Check return quantity and amount"
            );
        }

        BigDecimal adjusted = BigDecimal.ZERO;

        if (bill.mode() == Pos.Mode.CREDIT) {

            Long customerId = repo.customer(
                    shop,
                    id
            );

            BigDecimal pending = credit.due(
                    shop,
                    customerId,
                    id
            );

            adjusted = pending.min(amount);
        }

        long revision = detail.history().size()
                + repo.payments(shop, id);

        return new Quote(

                revision,

                amount,

                gst,

                adjusted,

                amount.subtract(adjusted)
        );
    }

    @Transactional(
            isolation = Isolation.READ_COMMITTED
    )
    public Detail save(

            Jwt jwt,

            long id,

            long revision,

            Form form
    ) {

        AppUser user = user(jwt);

        long shop = user.getShop().getId();

        var receipt = sales.receipt(jwt, id);

        if (receipt.bill().mode() == Pos.Mode.CREDIT) {

            credit.lock(

                    shop,

                    user.getId(),

                    repo.customer(shop, id)
            );
        }

        repo.lock(shop, id);

        var previous = repo.previous(
                shop,
                form.requestId()
        );

        if (previous.isPresent()) {

            Entry entry = previous.get();

            if (
                    entry.saleId() != id

                            || entry.actorId() != user.getId()

                            || entry.productId() != form.productId()

                            || entry.quantity().compareTo(
                            form.quantity()
                    ) != 0

                            || !entry.mode().equals(form.mode())

                            || (entry.movementId() != null)
                            != form.restock()

                            || !entry.reason().equals(
                            form.reason().strip()
                    )
            ) {

                throw new ConflictException(
                        "Request ID already used"
                );
            }

            return detail(jwt, id);
        }

        Quote quote = calculate(

                shop,

                new Detail(
                        receipt,
                        repo.history(shop, id)
                ),

                form
        );

        if (quote.revision() != revision) {

            throw new ConflictException(
                    "Bill changed. Preview again."
            );
        }

        Long movement = null;

        if (form.restock()) {

            Product product = em.getReference(
                    Product.class,
                    form.productId()
            );

            var stockMovement = stock.postAdjustment(

                    user,

                    product,

                    MovementType.ADJUSTMENT_IN,

                    form.quantity(),

                    "POS return #" + id,

                    UUID.randomUUID().toString()
            );

            em.flush();

            if (
                    stockMovement.getQuantityChange()
                            .compareTo(form.quantity()) != 0
            ) {

                throw new ConflictException(
                        "Stock movement mismatch"
                );
            }

            movement = stockMovement.getId();
        }

        repo.save(

                shop,

                id,

                user.getId(),

                form,

                quote,

                movement
        );

        return detail(jwt, id);
    }
}