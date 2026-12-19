package com.electromart.customer.service;

import com.electromart.common.exception.BadRequestException;
import com.electromart.common.exception.ConflictException;
import com.electromart.common.exception.ResourceNotFoundException;
import com.electromart.common.response.PageResponse;
import com.electromart.customer.dto.CustomerRequest;
import com.electromart.customer.dto.CustomerResponse;
import com.electromart.customer.dto.CustomerStatusRequest;
import com.electromart.customer.entity.Customer;
import com.electromart.customer.repository.CustomerRepository;
import com.electromart.security.service.CurrentUserAccessService;
import com.electromart.user.entity.AppUser;
import com.electromart.user.enums.Role;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CustomerService {

    private static final String DUPLICATE = "This phone number is already registered in your shop.";
    private static final String STALE = "Customer changed. Reload the latest details and try again.";

    private final CustomerRepository customers;
    private final CurrentUserAccessService currentUser;

    public CustomerService(CustomerRepository customers, CurrentUserAccessService currentUser) {
        this.customers = customers;
        this.currentUser = currentUser;
    }

    public PageResponse<CustomerResponse> list(Jwt jwt, String search, Boolean active,
                                               int page, int size) {
        AppUser user = authorize(jwt, false);
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new BadRequestException("Use page >= 0 and size between 1 and 100.");
        }
        String term = search == null ? "" : search.strip();
        if (term.length() > 150) {
            throw new BadRequestException("Search cannot exceed 150 characters.");
        }
        if (user.getRole() == Role.CASHIER) {
            active = Boolean.TRUE;
        }
        var pageable = PageRequest.of(page, size, Sort.by("id").descending());
        return PageResponse.from(customers.search(user.getShop().getId(), term, active, pageable)
                .map(CustomerResponse::from));
    }

    public CustomerResponse get(Jwt jwt, Long id) {
        AppUser user = authorize(jwt, false);
        return CustomerResponse.from(find(user, id));
    }

    @Transactional
    public CustomerResponse create(Jwt jwt, CustomerRequest request) {
        AppUser user = authorize(jwt, false);
        if (request.version() != null) {
            throw new BadRequestException("Do not send version for a new customer.");
        }
        if (user.getRole() == Role.CASHIER && request.creditLimit().signum() != 0) {
            throw new AccessDeniedException("Cashiers cannot set a credit limit.");
        }
        checkPhone(user, request.phone());
        return save(new Customer(user.getShop(), request));
    }

    @Transactional
    public CustomerResponse update(Jwt jwt, Long id, CustomerRequest request) {
        AppUser user = authorize(jwt, true);
        Customer customer = find(user, id);
        checkVersion(customer, request.version());
        if (!customer.getPhone().equals(request.phone())) {
            checkPhone(user, request.phone());
        }
        customer.updateDetails(request);
        return save(customer);
    }

    @Transactional
    public CustomerResponse setStatus(Jwt jwt, Long id, CustomerStatusRequest request) {
        AppUser user = authorize(jwt, true);
        Customer customer = find(user, id);
        checkVersion(customer, request.version());
        customer.setActive(request.active());
        return save(customer);
    }

    // Check the current database role as well as the JWT permissions.
    private AppUser authorize(Jwt jwt, boolean managerRequired) {
        AppUser user = currentUser.requireActiveUser(jwt);
        Role role = user.getRole();
        if (role == Role.SHOP_ADMIN || role == Role.MANAGER
                || (!managerRequired && role == Role.CASHIER)) {
            return user;
        }
        throw new AccessDeniedException("Customer access denied.");
    }

    private Customer find(AppUser user, Long id) {
        return customers.findByIdAndShop_Id(id, user.getShop().getId())
                .filter(c -> user.getRole() != Role.CASHIER || c.isActive())
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found."));
    }

    private void checkPhone(AppUser user, String phone) {
        if (customers.existsByShop_IdAndPhone(user.getShop().getId(), phone)) {
            throw new ConflictException(DUPLICATE);
        }
    }

    private void checkVersion(Customer customer, Long version) {
        if (version == null) {
            throw new BadRequestException("Version is required for updates.");
        }
        if (customer.getVersion() != version.longValue()) {
            throw new ConflictException(STALE);
        }
    }

    private CustomerResponse save(Customer customer) {
        try {
            return CustomerResponse.from(customers.saveAndFlush(customer));
        } catch (OptimisticLockingFailureException ex) {
            throw new ConflictException(STALE);
        } catch (DataIntegrityViolationException ex) {
            // A simultaneous save can pass checkPhone before the unique index is updated.
            String message = ex.getMostSpecificCause().getMessage();
            if (message != null && message.contains("uk_customers_shop_phone")) {
                throw new ConflictException(DUPLICATE);
            }
            throw ex;
        }
    }
}
