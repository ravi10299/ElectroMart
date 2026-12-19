package com.electromart.purchase.service;

import com.electromart.common.exception.BadRequestException;
import com.electromart.common.exception.ConflictException;
import com.electromart.common.exception.ResourceNotFoundException;
import com.electromart.common.response.PageResponse;

import com.electromart.inventory.service.InventoryPostingService;

import com.electromart.product.entity.Product;
import com.electromart.product.enums.ProductUnit;
import com.electromart.product.repository.ProductRepository;

import com.electromart.purchase.dto.PurchaseRequest;
import com.electromart.purchase.dto.PurchaseResponse;

import com.electromart.purchase.entity.Purchase;
import com.electromart.purchase.entity.PurchaseItem;
import com.electromart.purchase.repository.PurchaseRepository;

import com.electromart.security.service.CurrentUserAccessService;

import com.electromart.supplier.entity.Supplier;
import com.electromart.supplier.repository.SupplierRepository;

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
import java.math.RoundingMode;

import java.time.LocalDate;
import java.time.ZoneId;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

@Service
@RequiredArgsConstructor
public class PurchaseService {

    private static final BigDecimal ZERO =
            new BigDecimal("0.00");

    private static final BigDecimal MAX_AMOUNT =
            new BigDecimal("999999999999.99");

    private final PurchaseRepository purchaseRepository;

    private final SupplierRepository supplierRepository;

    private final ProductRepository productRepository;

    private final CurrentUserAccessService currentUserAccessService;

    private final InventoryPostingService inventoryPostingService;


    // Purchase History

    @Transactional(readOnly = true)
    public PageResponse<PurchaseResponse.Summary> getPurchases(
            Jwt jwt,
            int page,
            int size,
            String search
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

        return PageResponse.from(

                purchaseRepository.searchPurchases(

                        user.getShop().getId(),

                        keyword,

                        PageRequest.of(
                                page,
                                size,
                                Sort.by(Sort.Direction.DESC, "id")
                        )

                ).map(this::toSummary)

        );
    }


    // Get Complete Purchase Invoice

    @Transactional(readOnly = true)
    public PurchaseResponse getPurchase(
            Jwt jwt,
            Long id
    ) {

        AppUser user = requireAuthorizedUser(jwt);

        Purchase purchase = purchaseRepository

                .findByIdAndShop_Id(
                        id,
                        user.getShop().getId()
                )

                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Purchase not found"
                        )
                );

        return toResponse(purchase);
    }


    // Create and Post Purchase

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PurchaseResponse createPurchase(
            Jwt jwt,
            PurchaseRequest request
    ) {

        AppUser user = requireAuthorizedUser(jwt);

        Long shopId = user.getShop().getId();

        LocalDate today = LocalDate.now(
                ZoneId.of("Asia/Kolkata")
        );

        if (request.purchaseDate().isAfter(today)) {

            throw new BadRequestException(
                    "Purchase date cannot be in the future"
            );
        }

        String invoiceNumber =
                request.invoiceNumber().trim();


        // Lock Supplier

        Supplier supplier = supplierRepository

                .findForUpdate(
                        request.supplierId(),
                        shopId
                )

                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Supplier not found"
                        )
                );

        if (!supplier.isActive()) {

            throw new BadRequestException(
                    "Supplier is inactive"
            );
        }


        // Duplicate Invoice Validation

        if (purchaseRepository
                .existsByShop_IdAndSupplier_IdAndInvoiceNumberIgnoreCase(
                        shopId,
                        supplier.getId(),
                        invoiceNumber
                )) {

            throw new ConflictException(
                    "This supplier invoice already exists"
            );
        }


        // Collect Unique Product IDs

        Set<Long> productIds = new TreeSet<>();

        for (PurchaseRequest.Item item : request.items()) {

            if (!productIds.add(item.productId())) {

                throw new BadRequestException(
                        "Duplicate products are not allowed in one invoice"
                );
            }
        }


        // Lock Products in Consistent ID Order

        Map<Long, Product> products = new HashMap<>();

        for (Long productId : productIds) {

            Product product = productRepository

                    .findForUpdate(productId, shopId)

                    .orElseThrow(() ->
                            new ResourceNotFoundException(
                                    "Product not found: " + productId
                            )
                    );

            if (!product.isActive()) {

                throw new BadRequestException(
                        "Product is inactive: " + product.getName()
                );
            }

            products.put(productId, product);
        }


        // Create Purchase Header

        Purchase purchase = new Purchase();

        purchase.setShop(user.getShop());

        purchase.setSupplier(supplier);

        purchase.setCreatedBy(user);

        purchase.setSupplierName(
                supplier.getCompanyName()
        );

        purchase.setSupplierCode(
                supplier.getSupplierCode()
        );

        purchase.setInvoiceNumber(invoiceNumber);

        purchase.setPurchaseDate(
                request.purchaseDate()
        );

        purchase.setNotes(
                normalize(request.notes())
        );


        // Calculate Invoice Items

        BigDecimal subtotal = ZERO;

        BigDecimal totalDiscount = ZERO;

        BigDecimal totalTax = ZERO;

        BigDecimal grandTotal = ZERO;

        for (PurchaseRequest.Item requestItem : request.items()) {

            Product product = products.get(
                    requestItem.productId()
            );

            PurchaseItem item = createItem(
                    product,
                    requestItem
            );

            purchase.addItem(item);

            subtotal = subtotal.add(
                    item.getGrossAmount()
            );

            totalDiscount = totalDiscount.add(
                    item.getDiscountAmount()
            );

            totalTax = totalTax.add(
                    item.getTaxAmount()
            );

            grandTotal = grandTotal.add(
                    item.getLineTotal()
            );
        }


        // Validate Final Invoice Amounts

        validateAmount(subtotal);

        validateAmount(totalDiscount);

        validateAmount(totalTax);

        validateAmount(grandTotal);

        if (grandTotal.signum() <= 0) {

            throw new BadRequestException(
                    "Purchase total must be greater than zero"
            );
        }

        BigDecimal paidAmount =
                money(request.paidAmount());

        if (paidAmount.compareTo(grandTotal) > 0) {

            throw new BadRequestException(
                    "Paid amount cannot exceed grand total"
            );
        }

        purchase.setSubtotal(subtotal);

        purchase.setDiscountAmount(totalDiscount);

        purchase.setTaxAmount(totalTax);

        purchase.setGrandTotal(grandTotal);

        purchase.setPaidAmount(paidAmount);


        // Save Invoice and Update Stock

        try {

            Purchase savedPurchase =
                    purchaseRepository.saveAndFlush(purchase);

            inventoryPostingService.receivePurchase(
                    savedPurchase
            );

            purchaseRepository.flush();

            return toResponse(savedPurchase);

        } catch (DataIntegrityViolationException ex) {

            throw new ConflictException(
                    "Purchase conflicts with existing data"
            );
        }
    }


    // Calculate Individual Purchase Item

    private PurchaseItem createItem(
            Product product,
            PurchaseRequest.Item request
    ) {

        validateQuantity(
                product.getUnit(),
                request.quantity()
        );

        BigDecimal grossAmount = money(

                request.quantity()
                        .multiply(request.unitPrice())

        );

        BigDecimal discountAmount =
                money(request.discountAmount());

        if (discountAmount.compareTo(grossAmount) > 0) {

            throw new BadRequestException(
                    "Discount exceeds product gross amount"
            );
        }

        BigDecimal taxableAmount =
                grossAmount.subtract(discountAmount);

        BigDecimal taxAmount = money(

                taxableAmount

                        .multiply(request.gstRate())

                        .movePointLeft(2)

        );

        BigDecimal lineTotal =
                taxableAmount.add(taxAmount);

        validateAmount(grossAmount);

        validateAmount(taxAmount);

        validateAmount(lineTotal);

        PurchaseItem item = new PurchaseItem();

        item.setProduct(product);

        item.setProductName(product.getName());

        item.setSku(product.getSku());

        item.setUnit(product.getUnit());

        item.setQuantity(request.quantity());

        item.setUnitPrice(money(request.unitPrice()));

        item.setGrossAmount(grossAmount);

        item.setDiscountAmount(discountAmount);

        item.setTaxableAmount(taxableAmount);

        item.setGstRate(request.gstRate());

        item.setTaxAmount(taxAmount);

        item.setLineTotal(lineTotal);

        return item;
    }


    // Quantity Validation

    private void validateQuantity(
            ProductUnit unit,
            BigDecimal quantity
    ) {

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


    // Monetary Amount Validation

    private void validateAmount(BigDecimal amount) {

        if (amount.signum() < 0
                || amount.compareTo(MAX_AMOUNT) > 0) {

            throw new BadRequestException(
                    "Invoice amount exceeds supported limits"
            );
        }
    }


    // Financial Rounding

    private BigDecimal money(BigDecimal value) {

        return value.setScale(
                2,
                RoundingMode.HALF_UP
        );
    }


    // Verify Current Database Role

    private AppUser requireAuthorizedUser(Jwt jwt) {

        AppUser user =
                currentUserAccessService.requireActiveUser(jwt);

        if (user.getRole() != Role.SHOP_ADMIN
                && user.getRole() != Role.MANAGER) {

            throw new AccessDeniedException(
                    "You do not have permission to manage purchases"
            );
        }

        return user;
    }


    // Map Purchase Summary

    private PurchaseResponse.Summary toSummary(
            Purchase purchase
    ) {

        BigDecimal dueAmount = purchase.getGrandTotal()
                .subtract(purchase.getPaidAmount());

        String paymentStatus;

        if (dueAmount.signum() == 0) {

            paymentStatus = "PAID";

        } else if (purchase.getPaidAmount().signum() == 0) {

            paymentStatus = "UNPAID";

        } else {

            paymentStatus = "PARTIAL";
        }

        return new PurchaseResponse.Summary(

                purchase.getId(),

                purchase.getSupplier().getId(),

                purchase.getSupplierName(),

                purchase.getSupplierCode(),

                purchase.getInvoiceNumber(),

                purchase.getPurchaseDate(),

                purchase.getSubtotal(),

                purchase.getDiscountAmount(),

                purchase.getSubtotal()
                        .subtract(purchase.getDiscountAmount()),

                purchase.getTaxAmount(),

                purchase.getGrandTotal(),

                purchase.getPaidAmount(),

                dueAmount,

                paymentStatus,

                purchase.getCreatedBy().getId(),

                purchase.getCreatedAt()

        );
    }


    // Map Complete Invoice

    private PurchaseResponse toResponse(Purchase purchase) {

        return new PurchaseResponse(

                toSummary(purchase),

                purchase.getNotes(),

                purchase.getItems()
                        .stream()
                        .map(item ->
                                new PurchaseResponse.Item(

                                        item.getId(),

                                        item.getProduct().getId(),

                                        item.getProductName(),

                                        item.getSku(),

                                        item.getUnit(),

                                        item.getQuantity(),

                                        item.getUnitPrice(),

                                        item.getGrossAmount(),

                                        item.getDiscountAmount(),

                                        item.getTaxableAmount(),

                                        item.getGstRate(),

                                        item.getTaxAmount(),

                                        item.getLineTotal()
                                )
                        )
                        .toList()

        );
    }


    private String normalize(String value) {

        return value == null || value.isBlank()
                ? null
                : value.trim();
    }

}