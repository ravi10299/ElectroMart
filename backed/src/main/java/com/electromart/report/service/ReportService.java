package com.electromart.report.service;

import com.electromart.common.exception.BadRequestException;
import com.electromart.report.dto.ReportDto.*;
import com.electromart.report.repository.ReportRepository;
import com.electromart.security.service.CurrentUserAccessService;
import com.electromart.user.enums.Role;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
@Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
public class ReportService {
    private final CurrentUserAccessService access;
    private final ReportRepository repo;

    public ReportService(CurrentUserAccessService access, ReportRepository repo) {
        this.access=access;
        this.repo=repo;
    }

    private BigDecimal sum(Sheet sheet,String label) {
        int i=sheet.columns().indexOf(label);
        return sheet.rows().stream().map(row -> new BigDecimal(row.get(i).toString()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private Sheet monthly(Sheet daily) {
        Map<String,BigDecimal[]> sums = new TreeMap<>();
        for (var row : daily.rows()) {
            String month = row.getFirst().toString().substring(0,7);
            var values = sums.computeIfAbsent(month, k -> {
                var totals = new BigDecimal[daily.columns().size()-1];
                Arrays.fill(totals, BigDecimal.ZERO);
                return totals;
            });
            for (int i=0; i<values.length; i++)
                values[i] = values[i].add(new BigDecimal(row.get(i+1).toString()));
        }
        List<List<Object>> rows = new ArrayList<>();
        sums.forEach((month, values) -> {
            List<Object> row = new ArrayList<>();
            row.add(month);
            row.addAll(Arrays.asList(values));
            rows.add(row);
        });
        return new Sheet("Monthly sales",daily.columns(),rows);
    }

    public Result load(Jwt jwt, LocalDate from, LocalDate to) {
        var u=access.requireActiveUser(jwt);
        if (!Set.of(Role.SHOP_ADMIN,Role.MANAGER,Role.ACCOUNTANT).contains(u.getRole()))
            throw new AccessDeniedException("Report access denied");
        if (from.getYear()<1000 || to.getYear()>=9999 || from.isAfter(to)
                || ChronoUnit.DAYS.between(from,to)>=366)
            throw new BadRequestException("Choose a valid range of up to 366 days");

        long shop=u.getShop().getId();
        var end=to.plusDays(1);
        var daily=repo.sales(shop,from,end,false);
        var expenses=repo.expenses(shop,from,end);
        var dues=repo.dues(shop);
        var cost=repo.cost(shop,from,end);

        var sales=sum(daily,"Billed INR");
        var returned=sum(daily,"Returned INR");
        var net=sales.subtract(returned);
        var gst=sum(daily,"Net GST INR");
        var income=net.subtract(gst);
        var gross=income.subtract(cost.amount());
        var spent=sum(expenses,"Amount INR");
        var profit=gross.subtract(spent);
        String note="Estimated using pre-tax product cost. Current cost used for "
                +cost.fallback()+" sale or restock lines without saved cost.";

        Sheet pnl=new Sheet("Estimated P&L",List.of("Metric","Amount INR"),List.of(
                List.of("Billed including GST",sales),
                List.of("Returns including GST",returned),
                List.of("Net sales including GST",net),
                List.of("Net GST",gst),
                List.of("Net sales excluding GST",income),
                List.of("Estimated cost of goods sold",cost.amount()),
                List.of("Estimated gross profit",gross),
                List.of("Active expenses",spent),
                List.of("Estimated operating profit",profit)
        ));
        return new Result(from,to,sales,returned,net,spent,profit,sum(dues,"Due INR"),note,
                List.of(pnl,daily,monthly(daily),repo.purchases(shop,from,end),
                        expenses,repo.returns(shop,from,end),repo.top(shop,from,end),dues,repo.stock(shop)));
    }
}