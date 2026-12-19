package com.electromart.inventory.service;

import com.electromart.common.exception.BadRequestException;

import com.electromart.inventory.entity.InventoryStock;
import com.electromart.inventory.entity.StockMovement;
import com.electromart.inventory.entity.StockMovement.MovementType;

import com.electromart.inventory.repository.InventoryStockRepository;
import com.electromart.inventory.repository.StockMovementRepository;

import com.electromart.product.entity.Product;
import com.electromart.product.enums.ProductUnit;

import com.electromart.purchase.entity.Purchase;
import com.electromart.purchase.entity.PurchaseItem;

import com.electromart.user.entity.AppUser;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Comparator;

@Service
@RequiredArgsConstructor
public class InventoryPostingService {

    private static final BigDecimal MAX_STOCK =
            new BigDecimal("999999999999.999");

    private final InventoryStockRepository stockRepository;

    private final StockMovementRepository movementRepository;


    // Existing Purchase Management Method
    // Caller must lock product rows before calling.

    @Transactional(propagation = Propagation.MANDATORY)
    public void receivePurchase(Purchase purchase) {

        for (PurchaseItem item : purchase.getItems()
                .stream()
                .sorted(Comparator.comparing(
                        value -> value.getProduct().getId()
                ))
                .toList()) {

            postMovement(

                    purchase.getCreatedBy(),

                    item.getProduct(),

                    purchase,

                    MovementType.PURCHASE_IN,

                    item.getQuantity(),

                    null,

                    null

            );
        }
    }


    // Manual Stock Adjustment
    // Caller must hold the product row lock.

    @Transactional(propagation = Propagation.MANDATORY)
    public StockMovement postAdjustment(

            AppUser user,

            Product product,

            MovementType movementType,

            BigDecimal quantity,

            String reason,

            String requestId

    ) {

        if (quantity.signum() <= 0) {

            throw new BadRequestException(
                    "Quantity must be greater than zero"
            );
        }

        if (movementType != MovementType.OPENING_STOCK
                && movementType != MovementType.ADJUSTMENT_IN
                && movementType != MovementType.ADJUSTMENT_OUT) {

            throw new BadRequestException(
                    "Invalid manual stock movement type"
            );
        }

        BigDecimal quantityChange =
                movementType == MovementType.ADJUSTMENT_OUT

                        ? quantity.negate()

                        : quantity;

        return postMovement(

                user,

                product,

                null,

                movementType,

                quantityChange,

                reason,

                requestId

        );
    }


    // Common Stock Posting Logic

    private StockMovement postMovement(

            AppUser user,

            Product product,

            Purchase purchase,

            MovementType movementType,

            BigDecimal quantityChange,

            String reason,

            String requestId

    ) {

        Long shopId = user.getShop().getId();

        if (!shopId.equals(product.getShop().getId())) {

            throw new BadRequestException(
                    "Invalid product shop association"
            );
        }

        validateQuantity(
                product.getUnit(),
                quantityChange
        );

        if (movementType == MovementType.OPENING_STOCK
                && movementRepository.existsByShop_IdAndProduct_Id(
                shopId,
                product.getId()
        )) {

            throw new BadRequestException(
                    "Opening stock is allowed only before the first stock movement"
            );
        }

        InventoryStock stock = stockRepository

                .findByShop_IdAndProduct_Id(
                        shopId,
                        product.getId()
                )

                .orElseGet(() -> {

                    InventoryStock newStock =
                            new InventoryStock();

                    newStock.setShop(user.getShop());

                    newStock.setProduct(product);

                    newStock.setQuantity(BigDecimal.ZERO);

                    return newStock;

                });

        if (movementType == MovementType.OPENING_STOCK
                && stock.getQuantity().signum() != 0) {

            throw new BadRequestException(
                    "Opening stock requires an empty stock balance"
            );
        }

        BigDecimal newQuantity =
                stock.getQuantity().add(quantityChange);

        if (newQuantity.signum() < 0) {

            throw new BadRequestException(
                    "Insufficient available stock"
            );
        }

        if (newQuantity.compareTo(MAX_STOCK) > 0) {

            throw new BadRequestException(
                    "Stock quantity exceeds supported limit"
            );
        }

        stock.setQuantity(newQuantity);

        stockRepository.save(stock);


        // Create Stock History Record

        StockMovement movement = new StockMovement();

        movement.setShop(user.getShop());

        movement.setProduct(product);

        movement.setPurchase(purchase);

        movement.setCreatedBy(user);

        movement.setMovementType(movementType);

        movement.setQuantityChange(quantityChange);

        movement.setBalanceAfter(newQuantity);

        movement.setReason(reason);

        movement.setRequestId(requestId);

        return movementRepository.saveAndFlush(movement);
    }


    // Validate Quantity Based On Product Unit

    private void validateQuantity(

            ProductUnit unit,

            BigDecimal quantity

    ) {

        if (quantity.signum() == 0
                || quantity.stripTrailingZeros().scale() > 3) {

            throw new BadRequestException(
                    "Invalid stock quantity"
            );
        }

        boolean fractionalAllowed =
                unit == ProductUnit.METER
                        || unit == ProductUnit.KG;

        if (!fractionalAllowed
                && quantity.stripTrailingZeros().scale() > 0) {

            throw new BadRequestException(
                    "Whole number quantity required for unit " + unit
            );
        }
    }

}