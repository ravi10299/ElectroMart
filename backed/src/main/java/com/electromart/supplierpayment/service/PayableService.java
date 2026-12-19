package com.electromart.supplierpayment.service;

import com.electromart.common.exception.*;
import com.electromart.security.service.CurrentUserAccessService;
import com.electromart.supplierpayment.dto.PayableDto.*;
import com.electromart.supplierpayment.repository.*;
import com.electromart.user.entity.AppUser;
import com.electromart.user.enums.Role;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.time.*;
import java.util.*;

@Service
public class PayableService {
    private final CurrentUserAccessService access;
    private final InvoiceSourceRepository sources;
    private final PayableRepository repo;

    public PayableService(CurrentUserAccessService access, InvoiceSourceRepository sources,
                          PayableRepository repo) {
        this.access=access;
        this.sources=sources;
        this.repo=repo;
    }

    private AppUser actor(Jwt jwt) {
        var u=access.requireActiveUser(jwt);
        if (u.getRole()!=Role.SHOP_ADMIN && u.getRole()!=Role.ACCOUNTANT)
            throw new AccessDeniedException("Supplier payment access denied");
        return u;
    }

    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Book book(Jwt jwt) {
        long shop=actor(jwt).getShop().getId();
        return new Book(sources.list(shop),repo.bills(shop),repo.history(shop));
    }

    @Transactional
    public boolean open(Jwt jwt, Open f) {
        var u=actor(jwt);
        long shop=u.getShop().getId();
        String number=f.number().strip().toUpperCase(Locale.ROOT);
        if (number.isBlank() || number.length()>80 || f.date().getYear()<1000
                || f.date().isAfter(LocalDate.now(ZoneId.of("Asia/Kolkata")))
                || f.total().signum()<=0 || f.prior().signum()<0 || f.prior().compareTo(f.total())>0)
            throw new BadRequestException("Check invoice date, total and prior payment");
        var src=sources.resolve(shop,f);
        if ("PURCHASE".equals(src.type()) &&
                ((src.total()!=null && src.total().compareTo(f.total())!=0)
                        || (src.paid()!=null && src.paid().compareTo(f.prior())!=0)
                        || (src.number()!=null && !src.number().isBlank()
                        && !src.number().strip().equalsIgnoreCase(number))))
            throw new ConflictException("Purchase figures changed. Refresh and verify.");
        try {
            repo.open(shop,u.getId(),src,f,number);
        } catch (DuplicateKeyException ex) {
            throw new ConflictException("Invoice already registered");
        }
        return true;
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Receipt pay(Jwt jwt, Pay f) {
        var u=actor(jwt);
        long shop=u.getShop().getId();
        String ref="CASH".equals(f.mode()) ? null : f.reference().strip().toUpperCase(Locale.ROOT);
        if (!Set.of("CASH","UPI","BANK").contains(f.mode()) || f.amount().signum()<=0
                || (ref!=null && (ref.isBlank() || ref.length()>80)))
            throw new BadRequestException("Check amount, mode and reference");
        var opening=repo.lock(shop,f.invoiceId())
                .orElseThrow(() -> new ResourceNotFoundException("Invoice not found"));
        var prior=repo.previous(shop,f.requestId());
        if (prior.isPresent()) {
            var p=prior.get();
            if (p.actorId()!=u.getId() || p.invoiceId()!=f.invoiceId()
                    || p.amount().compareTo(f.amount())!=0 || !p.mode().equals(f.mode())
                    || !Objects.equals(p.reference(),ref)
                    || p.balance().add(p.amount()).compareTo(f.expectedDue())!=0)
                throw new ConflictException("Request ID already used");
            return p;
        }
        var due=opening.subtract(repo.paid(shop,f.invoiceId()));
        if (due.compareTo(f.expectedDue())!=0)
            throw new ConflictException("Balance changed. Refresh first.");
        if (f.amount().compareTo(due)>0)
            throw new BadRequestException("Amount exceeds outstanding balance");
        try {
            repo.add(shop,u.getId(),f,ref,due.subtract(f.amount()));
        } catch (DuplicateKeyException ex) {
            throw new ConflictException("Reference or payment already recorded");
        }
        return repo.previous(shop,f.requestId()).orElseThrow();
    }
}