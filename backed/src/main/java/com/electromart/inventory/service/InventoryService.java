package com.electromart.inventory.service;

import com.electromart.common.exception.BadRequestException;
import com.electromart.common.exception.ConflictException;
import com.electromart.common.exception.ResourceNotFoundException;

import com.electromart.common.response.PageResponse;

import com.electromart.inventory.dto.*;
import com.electromart.inventory.entity.StockMovement;
import com.electromart.inventory.entity.StockMovement.MovementType;

import com.electromart.inventory.repository.InventoryStockRepository;
import com.electromart.inventory.repository.StockMovementRepository;

import com.electromart.product.entity.Product;
import com.electromart.product.repository.ProductRepository;

import com.electromart.security.service.CurrentUserAccessService;

import com.electromart.user.entity.AppUser;
import com.electromart.user.enums.Role;

import lombok.RequiredArgsConstructor;

import org.springframework.dao.DataIntegrityViolationException;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class InventoryService {

    private final InventoryStockRepository stockRepository;

    private final StockMovementRepository movementRepository;

    private final ProductRepository productRepository;

    private final InventoryPostingService inventoryPostingService;

    private final CurrentUserAccessService currentUserAccessService;

    private static final Set<String> VALID_STATUS = Set.of(

            "ALL",
            "IN_STOCK",
            "LOW_STOCK",
            "OUT_OF_STOCK"

    );


    // Get Inventory List

    @Transactional(readOnly = true)
    public PageResponse<InventoryRow> getInventory(

            Jwt jwt,

            int page,

            int size,

            String search,

            Long categoryId,

            String status

    ) {

        AppUser user = requireReader(jwt);

        validatePagination(page, size);

        String keyword =
                search == null ? "" : search.trim();

        if (keyword.length() > 150) {

            throw new BadRequestException(
                    "Search text is too long"
            );
        }

        String stockStatus = status == null

                ? "ALL"

                : status.trim().toUpperCase(Locale.ROOT);

        if (!VALID_STATUS.contains(stockStatus)) {

            throw new BadRequestException(
                    "Invalid stock status"
            );
        }

        return PageResponse.from(

                stockRepository.searchInventory(

                        user.getShop().getId(),

                        keyword,

                        categoryId,

                        stockStatus,

                        PageRequest.of(page, size)

                )
        );
    }


    // Inventory Summary Cards

    @Transactional(readOnly = true)
    public InventorySummary getSummary(Jwt jwt) {

        AppUser user = requireReader(jwt);

        return stockRepository.getSummary(
                user.getShop().getId()
        );
    }


    // Product Stock History

    @Transactional(readOnly = true)
    public PageResponse<StockMovementResponse> getMovements(

            Jwt jwt,

            Long productId,

            int page,

            int size

    ) {

        AppUser user = requireReader(jwt);

        validatePagination(page, size);

        Long shopId = user.getShop().getId();

        productRepository.findByIdAndShop_Id(
                productId,
                shopId
        ).orElseThrow(() ->
                new ResourceNotFoundException(
                        "Product not found"
                )
        );

        return PageResponse.from(

                movementRepository

                        .findAllByShop_IdAndProduct_Id(

                                shopId,

                                productId,

                                PageRequest.of(
                                        page,
                                        size,
                                        Sort.by(
                                                Sort.Direction.DESC,
                                                "id"
                                        )
                                )

                        )

                        .map(this::toResponse)

        );
    }


    // Opening Stock / Manual Adjustment

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public StockMovementResponse adjustStock(

            Jwt jwt,

            StockAdjustmentRequest request

    ) {

        AppUser user = requireManager(jwt);

        Long shopId = user.getShop().getId();

        MovementType type = request.movementType();

        if (type != MovementType.OPENING_STOCK
                && type != MovementType.ADJUSTMENT_IN
                && type != MovementType.ADJUSTMENT_OUT) {

            throw new BadRequestException(
                    "Invalid adjustment type"
            );
        }

        Product product = productRepository

                .findForUpdate(
                        request.productId(),
                        shopId
                )

                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Product not found"
                        )
                );

        String requestId = request.requestId().toString();

        String reason = request.reason().strip();

        BigDecimal expectedChange =
                type == MovementType.ADJUSTMENT_OUT

                        ? request.quantity().negate()

                        : request.quantity();


        // Prevent Duplicate Stock Posting

        var existing = movementRepository
                .findByShop_IdAndRequestId(shopId, requestId);

        if (existing.isPresent()) {

            StockMovement previous = existing.get();

            boolean sameRequest =

                    previous.getProduct().getId()
                            .equals(product.getId())

                            && previous.getCreatedBy().getId()
                            .equals(user.getId())

                            && previous.getMovementType() == type

                            && previous.getQuantityChange()
                            .compareTo(expectedChange) == 0

                            && Objects.equals(
                            previous.getReason(),
                            reason
                    );

            if (!sameRequest) {

                throw new ConflictException(
                        "Request ID already used for a different adjustment"
                );
            }

            return toResponse(previous);
        }


        // Post New Adjustment

        try {

            StockMovement movement =
                    inventoryPostingService.postAdjustment(

                            user,

                            product,

                            type,

                            request.quantity(),

                            reason,

                            requestId

                    );

            return toResponse(movement);

        } catch (DataIntegrityViolationException ex) {

            throw new ConflictException(
                    "Adjustment conflicts with existing data. Check stock history."
            );
        }
    }


    private void validatePagination(int page, int size) {

        if (page < 0 || size < 1 || size > 100) {

            throw new BadRequestException(
                    "Invalid pagination parameters"
            );
        }
    }


    private AppUser requireReader(Jwt jwt) {

        AppUser user =
                currentUserAccessService.requireActiveUser(jwt);

        if (user.getRole() != Role.SHOP_ADMIN
                && user.getRole() != Role.MANAGER
                && user.getRole() != Role.STAFF) {

            throw new AccessDeniedException(
                    "You do not have permission to view inventory"
            );
        }

        return user;
    }


    private AppUser requireManager(Jwt jwt) {

        AppUser user = requireReader(jwt);

        if (user.getRole() == Role.STAFF) {

            throw new AccessDeniedException(
                    "You do not have permission to adjust stock"
            );
        }

        return user;
    }


    private StockMovementResponse toResponse(
            StockMovement movement
    ) {

        return new StockMovementResponse(

                movement.getId(),

                movement.getProduct().getId(),

                movement.getMovementType(),

                movement.getQuantityChange(),

                movement.getBalanceAfter(),

                movement.getReason(),

                movement.getPurchase() == null

                        ? null

                        : movement.getPurchase().getId(),

                movement.getCreatedBy().getFullName(),

                movement.getCreatedAt()

        );
    }

}