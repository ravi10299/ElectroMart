package com.electromart.notification.service;

import com.electromart.notification.dto.NotificationDto;
import com.electromart.notification.dto.NotificationDto.Item;
import com.electromart.notification.repository.NotificationRepository;
import com.electromart.security.service.CurrentUserAccessService;
import com.electromart.user.enums.Role;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class NotificationService {

    private final CurrentUserAccessService access;

    private final NotificationRepository repo;

    public NotificationService(
            CurrentUserAccessService access,
            NotificationRepository repo
    ) {
        this.access = access;
        this.repo = repo;
    }

    @Transactional(readOnly = true)
    public NotificationDto load(
            Jwt jwt,
            boolean summary
    ) {

        return feed(
                jwt,
                summary,
                Set.of()
        );
    }

    @Transactional
    public NotificationDto mark(
            Jwt jwt,
            List<String> keys
    ) {

        return feed(
                jwt,
                false,
                new HashSet<>(keys)
        );
    }

    private NotificationDto feed(
            Jwt jwt,
            boolean summary,
            Set<String> keys
    ) {

        var u = access.requireActiveUser(jwt);

        var role = u.getRole();

        if (!Set.of(
                Role.SHOP_ADMIN,
                Role.MANAGER,
                Role.ACCOUNTANT
        ).contains(role)) {

            throw new AccessDeniedException(
                    "Notifications access denied"
            );
        }

        long shop = u.getShop().getId();

        long user = u.getId();

        List<Item> rows = new ArrayList<>();

        if (role != Role.ACCOUNTANT) {

            rows.addAll(
                    repo.stock(shop, user)
            );
        }

        rows.addAll(
                repo.dues(shop, user)
        );

        int unread = 0;

        List<Item> result = new ArrayList<>();

        for (var row : rows) {

            if (!row.seen()
                    && keys.contains(row.key())) {

                repo.mark(
                        shop,
                        user,
                        row.key()
                );

                row = new Item(

                        row.key(),

                        row.kind(),

                        row.title(),

                        row.code(),

                        row.value(),

                        row.unit(),

                        row.threshold(),

                        row.billedOn(),

                        true
                );
            }

            if (!row.seen()) {
                unread++;
            }

            if (!summary) {
                result.add(row);
            }
        }

        return new NotificationDto(
                unread,
                result
        );
    }
}