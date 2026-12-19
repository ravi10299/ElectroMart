package com.electromart.dashboard.service;

import com.electromart.dashboard.dto.DashboardDto;
import com.electromart.dashboard.dto.DashboardDto.*;
import com.electromart.dashboard.repository.DashboardRepository;
import com.electromart.report.repository.ReportRepository;
import com.electromart.security.service.CurrentUserAccessService;
import com.electromart.user.enums.Role;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;

import static java.math.BigDecimal.ZERO;

@Service
public class DashboardService {

    private final CurrentUserAccessService access;
    private final DashboardRepository repo;
    private final ReportRepository reports;

    public DashboardService(
            CurrentUserAccessService access,
            DashboardRepository repo,
            ReportRepository reports
    ) {
        this.access = access;
        this.repo = repo;
        this.reports = reports;
    }

    @Transactional(
            readOnly = true,
            isolation = Isolation.REPEATABLE_READ
    )
    public DashboardDto load(Jwt jwt) {

        var user = access.requireActiveUser(jwt);

        if (!Set.of(
                Role.SHOP_ADMIN,
                Role.MANAGER,
                Role.ACCOUNTANT
        ).contains(user.getRole())) {

            throw new AccessDeniedException(
                    "Dashboard access denied"
            );
        }

        long shop = user.getShop().getId();

        var now = LocalDateTime.now(
                ZoneId.of("Asia/Kolkata")
        ).withNano(0);

        var today = now.toLocalDate();

        var start = today.withDayOfMonth(1);

        var end = today.plusDays(1);

        var months = new LinkedHashMap<YearMonth, Point>();

        for (int i = 5; i >= 0; i--) {

            var key = YearMonth.from(
                    start.minusMonths(i)
            );

            months.put(
                    key,
                    new Point(
                            key.toString(),
                            ZERO,
                            ZERO
                    )
            );
        }

        BigDecimal sales = ZERO;
        BigDecimal revenue = ZERO;
        BigDecimal profit = ZERO;

        for (var d : repo.days(
                shop,
                start.minusMonths(5),
                end
        )) {

            var key = YearMonth.from(d.date());

            var p = months.get(key);

            months.put(
                    key,
                    new Point(
                            p.month(),
                            p.sales().add(d.sales()),
                            p.expenses().add(d.expenses())
                    )
            );

            var income = d.sales().subtract(d.gst());

            if (!d.date().isBefore(start)) {
                revenue = revenue.add(income);
            }

            if (d.date().equals(today)) {

                sales = d.sales();

                profit = income.subtract(
                        d.expenses()
                );
            }
        }

        var cost = reports.cost(
                shop,
                today,
                end
        );

        var top = reports.top(
                        shop,
                        start,
                        end
                ).rows()
                .stream()
                .limit(5)
                .map(r -> new Leader(
                        r.get(1).toString(),
                        r.get(2).toString(),
                        new BigDecimal(r.get(3).toString()),
                        new BigDecimal(r.get(4).toString())
                ))
                .toList();

        return new DashboardDto(
                now,
                sales,
                revenue,
                profit.subtract(cost.amount()),
                cost.fallback(),
                repo.counts(shop),
                List.copyOf(months.values()),
                repo.modes(shop, start, end),
                repo.recent(shop, end),
                top,
                repo.low(shop)
        );
    }
}