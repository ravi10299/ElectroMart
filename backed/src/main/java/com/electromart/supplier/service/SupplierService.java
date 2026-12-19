package com.electromart.supplier.service;

import com.electromart.common.exception.BadRequestException;
import com.electromart.common.exception.ConflictException;
import com.electromart.common.exception.ResourceNotFoundException;

import com.electromart.common.response.PageResponse;

import com.electromart.security.service.CurrentUserAccessService;

import com.electromart.supplier.dto.SupplierRequest;
import com.electromart.supplier.dto.SupplierResponse;
import com.electromart.supplier.dto.SupplierStatusRequest;

import com.electromart.supplier.entity.Supplier;
import com.electromart.supplier.mapper.SupplierMapper;
import com.electromart.supplier.repository.SupplierRepository;

import com.electromart.user.entity.AppUser;
import com.electromart.user.enums.Role;

import lombok.RequiredArgsConstructor;

import org.springframework.dao.DataIntegrityViolationException;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
@RequiredArgsConstructor
public class SupplierService {

    private final SupplierRepository supplierRepository;

    private final SupplierMapper supplierMapper;

    private final CurrentUserAccessService currentUserAccessService;


    // Get Suppliers With Pagination And Search

    @Transactional(readOnly = true)
    public PageResponse<SupplierResponse> getSuppliers(

            Jwt jwt,
            int page,
            int size,
            String search,
            Boolean active

    ) {

        AppUser user = requireAuthorizedUser(jwt);

        if (page < 0 || size < 1 || size > 100) {

            throw new BadRequestException(
                    "Invalid pagination parameters"
            );
        }

        String keyword = search == null
                ? ""
                : search.trim();

        if (keyword.length() > 150) {

            throw new BadRequestException(
                    "Search text is too long"
            );
        }

        Pageable pageable = PageRequest.of(
                page,
                size,
                Sort.by(Sort.Direction.DESC, "id")
        );

        Page<Supplier> suppliers =
                supplierRepository.searchSuppliers(

                        user.getShop().getId(),

                        keyword,

                        active,

                        pageable

                );

        return PageResponse.from(
                suppliers.map(supplierMapper::toResponse)
        );
    }


    // Get Supplier By ID

    @Transactional(readOnly = true)
    public SupplierResponse getSupplier(
            Jwt jwt,
            Long id
    ) {

        AppUser user = requireAuthorizedUser(jwt);

        Supplier supplier = findSupplier(
                id,
                user.getShop().getId()
        );

        return supplierMapper.toResponse(supplier);
    }


    // Create Supplier

    @Transactional
    public SupplierResponse createSupplier(
            Jwt jwt,
            SupplierRequest request
    ) {

        AppUser user = requireAuthorizedUser(jwt);

        Long shopId = user.getShop().getId();

        String supplierCode = request.supplierCode()
                .trim()
                .toUpperCase(Locale.ROOT);

        if (supplierRepository
                .existsByShop_IdAndSupplierCodeIgnoreCase(
                        shopId,
                        supplierCode
                )) {

            throw new ConflictException(
                    "Supplier code already exists"
            );
        }

        Supplier supplier = new Supplier();

        supplier.setShop(user.getShop());

        supplier.setSupplierCode(supplierCode);

        supplier.setOpeningBalance(
                request.openingBalance()
        );

        supplier.setActive(true);

        supplierMapper.updateEntity(
                supplier,
                request
        );

        return saveSupplier(supplier);
    }


    // Update Supplier

    @Transactional
    public SupplierResponse updateSupplier(
            Jwt jwt,
            Long id,
            SupplierRequest request
    ) {

        AppUser user = requireAuthorizedUser(jwt);

        Supplier supplier = findSupplier(
                id,
                user.getShop().getId()
        );

        if (!supplier.getSupplierCode()
                .equalsIgnoreCase(request.supplierCode().trim())) {

            throw new BadRequestException(
                    "Supplier code cannot be changed"
            );
        }

        if (supplier.getOpeningBalance()
                .compareTo(request.openingBalance()) != 0) {

            throw new BadRequestException(
                    "Opening balance cannot be changed"
            );
        }

        supplierMapper.updateEntity(
                supplier,
                request
        );

        return saveSupplier(supplier);
    }


    // Activate Or Deactivate Supplier

    @Transactional
    public SupplierResponse updateStatus(
            Jwt jwt,
            Long id,
            SupplierStatusRequest request
    ) {

        AppUser user = requireAuthorizedUser(jwt);

        Supplier supplier = findSupplier(
                id,
                user.getShop().getId()
        );

        supplier.setActive(request.active());

        return saveSupplier(supplier);
    }


    // Save Supplier

    private SupplierResponse saveSupplier(
            Supplier supplier
    ) {

        try {

            Supplier savedSupplier =
                    supplierRepository.saveAndFlush(supplier);

            return supplierMapper.toResponse(savedSupplier);

        } catch (DataIntegrityViolationException ex) {

            throw new ConflictException(
                    "Supplier conflicts with existing data"
            );
        }
    }


    // Find Supplier Within Current Shop

    private Supplier findSupplier(
            Long id,
            Long shopId
    ) {

        return supplierRepository

                .findByIdAndShop_Id(id, shopId)

                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Supplier not found"
                        )
                );
    }


    // Verify Current Database Role

    private AppUser requireAuthorizedUser(Jwt jwt) {

        AppUser user =
                currentUserAccessService.requireActiveUser(jwt);

        if (user.getRole() != Role.SHOP_ADMIN
                && user.getRole() != Role.MANAGER) {

            throw new AccessDeniedException(
                    "You do not have permission to manage suppliers"
            );
        }

        return user;
    }

}