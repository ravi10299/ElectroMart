package com.electromart.expense.service;

import com.electromart.common.exception.*;

import com.electromart.expense.dto.ExpenseDto.*;

import com.electromart.expense.repository.ExpenseRepository;

import com.electromart.security.service.CurrentUserAccessService;

import com.electromart.user.entity.AppUser;
import com.electromart.user.enums.Role;

import org.springframework.security.access.AccessDeniedException;

import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;

@Service
@Transactional(readOnly = true)
public class ExpenseService {

    private final CurrentUserAccessService access;

    private final ExpenseRepository repo;

    public ExpenseService(
            CurrentUserAccessService access,
            ExpenseRepository repo
    ) {

        this.access = access;
        this.repo = repo;
    }

    private AppUser user(
            Jwt jwt,
            boolean cancel
    ) {

        AppUser user = access.requireActiveUser(jwt);

        Role role = user.getRole();

        if (
                role == Role.SHOP_ADMIN
                        || role == Role.MANAGER
                        || (!cancel && role == Role.ACCOUNTANT)
        ) {

            return user;
        }

        throw new AccessDeniedException(
                "Expense access denied"
        );
    }

    public Report list(
            Jwt jwt,
            LocalDate month
    ) {

        var rows = repo.list(

                user(jwt, false)
                        .getShop()
                        .getId(),

                month.withDayOfMonth(1)
        );

        BigDecimal total = rows.stream()

                .filter(row ->
                        row.voidReason() == null
                )

                .map(Row::amount)

                .reduce(
                        BigDecimal.ZERO,
                        BigDecimal::add
                );

        return new Report(
                rows,
                total
        );
    }

    @Transactional(
            isolation = Isolation.READ_COMMITTED
    )
    public boolean add(
            Jwt jwt,
            Form form
    ) {

        AppUser user = user(jwt, false);

        long shop = user.getShop().getId();

        LocalDate today = LocalDate.now(
                ZoneId.of("Asia/Kolkata")
        );

        if (
                form.spentOn().getYear() < 1000
                        || form.spentOn().isAfter(today)
        ) {

            throw new BadRequestException(
                    "Invalid expense date"
            );
        }

        var previous = repo.previous(

                shop,

                user.getId(),

                form.requestId()
        );

        if (previous.isPresent()) {

            Row row = previous.get();

            if (
                    row.actorId() != user.getId()

                            || !row.spentOn().equals(
                            form.spentOn()
                    )

                            || row.amount().compareTo(
                            form.amount()
                    ) != 0

                            || !row.mode().equals(
                            form.mode()
                    )

                            || !row.category().equals(
                            form.category()
                    )

                            || !row.note().equals(
                            form.note().strip()
                    )
            ) {

                throw new ConflictException(
                        "Request ID already used"
                );
            }

            return true;
        }

        repo.add(
                shop,
                user.getId(),
                form
        );

        return true;
    }

    @Transactional
    public boolean cancel(

            Jwt jwt,

            long id,

            Cancel cancel
    ) {

        AppUser user = user(jwt, true);

        int updated = repo.cancel(

                user.getShop().getId(),

                user.getId(),

                id,

                cancel.reason()
        );

        if (updated != 1) {

            throw new ConflictException(
                    "Expense missing or already cancelled"
            );
        }

        return true;
    }
}