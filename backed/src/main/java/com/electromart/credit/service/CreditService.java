package com.electromart.credit.service;

import com.electromart.common.exception.BadRequestException;
import com.electromart.common.exception.ConflictException;

import com.electromart.credit.dto.CreditDto.*;
import com.electromart.credit.repository.CreditRepository;

import com.electromart.security.service.CurrentUserAccessService;
import com.electromart.user.entity.AppUser;
import com.electromart.user.enums.Role;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

@Service
@Transactional(
        readOnly = true,
        isolation = Isolation.REPEATABLE_READ
)
public class CreditService {

    private final CurrentUserAccessService access;

    private final CreditRepository repo;

    public CreditService(
            CurrentUserAccessService access,
            CreditRepository repo
    ) {
        this.access = access;
        this.repo = repo;
    }

    private AppUser user(Jwt jwt) {

        AppUser user = access.requireActiveUser(jwt);

        if (!Set.of(
                Role.SHOP_ADMIN,
                Role.MANAGER,
                Role.ACCOUNTANT
        ).contains(user.getRole())) {

            throw new AccessDeniedException(
                    "Credit access denied"
            );
        }

        return user;
    }

    public List<Account> search(
            Jwt jwt,
            String term,
            int page
    ) {

        if (page < 0 || term.length() > 120) {

            throw new BadRequestException(
                    "Invalid page or search"
            );
        }

        return repo.search(
                user(jwt).getShop().getId(),
                term.strip(),
                page
        );
    }

    public Ledger ledger(
            Jwt jwt,
            long id
    ) {

        return repo.ledger(
                user(jwt).getShop().getId(),
                id
        );
    }

    @Transactional(
            isolation = Isolation.READ_COMMITTED
    )
    public Ledger collect(
            Jwt jwt,
            long id,
            Payment payment
    ) {

        AppUser user = user(jwt);

        long shop = user.getShop().getId();

        long actor = user.getId();

        repo.lock(shop, actor, id);

        var due = repo.due(
                shop,
                id,
                payment.saleId()
        );

        var previous = repo.previous(
                shop,
                payment.requestId().toString()
        );

        if (previous.isPresent()) {

            Entry entry = previous.get();

            if (
                    entry.collectedBy() != actor
                            || entry.saleId() != payment.saleId()
                            || !entry.mode().equals(payment.mode())
                            || entry.amount().compareTo(
                            payment.amount()
                    ) != 0
            ) {

                throw new ConflictException(
                        "Request ID already used"
                );
            }

            return repo.ledger(shop, id);
        }

        if (due.compareTo(payment.expectedDue()) != 0) {

            throw new ConflictException(
                    "Balance changed. Reload the ledger."
            );
        }

        if (payment.amount().compareTo(due) > 0) {

            throw new BadRequestException(
                    "Payment exceeds bill balance"
            );
        }

        repo.save(
                shop,
                actor,
                payment
        );

        return repo.ledger(shop, id);
    }
}