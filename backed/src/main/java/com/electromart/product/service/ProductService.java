package com.electromart.product.service;

import com.electromart.brand.entity.Brand;
import com.electromart.brand.repository.BrandRepository;

import com.electromart.category.entity.Category;
import com.electromart.category.repository.CategoryRepository;

import com.electromart.common.exception.BadRequestException;
import com.electromart.common.exception.ConflictException;
import com.electromart.common.exception.ResourceNotFoundException;
import com.electromart.common.response.PageResponse;

import com.electromart.product.dto.*;
import com.electromart.product.entity.Product;
import com.electromart.product.enums.ProductUnit;
import com.electromart.product.repository.ProductRepository;

import com.electromart.security.service.CurrentUserAccessService;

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

import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository productRepository;

    private final CategoryRepository categoryRepository;

    private final BrandRepository brandRepository;

    private final CurrentUserAccessService currentUserAccessService;


    // Get Products

    @Transactional(readOnly = true)
    public PageResponse<ProductResponse> getProducts(

            Jwt jwt,
            int page,
            int size,
            String search,
            Long categoryId,
            Long brandId,
            Boolean active

    ) {

        AppUser user = requireReader(jwt);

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

        Page<Product> products =
                productRepository.searchProducts(

                        user.getShop().getId(),

                        keyword,

                        categoryId,

                        brandId,

                        active,

                        pageable

                );

        boolean showPurchasePrice =
                user.getRole() != Role.STAFF;

        return PageResponse.from(

                products.map(product ->
                        toResponse(product, showPurchasePrice)
                )

        );
    }


    // Get Product By ID

    @Transactional(readOnly = true)
    public ProductResponse getProduct(
            Jwt jwt,
            Long id
    ) {

        AppUser user = requireReader(jwt);

        Product product = findProduct(
                id,
                user.getShop().getId()
        );

        return toResponse(
                product,
                user.getRole() != Role.STAFF
        );
    }


    // Get Dropdown Options

    @Transactional(readOnly = true)
    public ProductOptionsResponse getOptions(Jwt jwt) {

        AppUser user = requireReader(jwt);

        Long shopId = user.getShop().getId();

        List<ProductOptionsResponse.Option> categories =
                categoryRepository
                        .findAllByShop_IdOrderByNameAsc(shopId)
                        .stream()
                        .map(category ->
                                new ProductOptionsResponse.Option(
                                        category.getId(),
                                        category.getName(),
                                        category.isActive()
                                )
                        )
                        .toList();

        List<ProductOptionsResponse.Option> brands =
                brandRepository
                        .findAllByShop_IdOrderByNameAsc(shopId)
                        .stream()
                        .map(brand ->
                                new ProductOptionsResponse.Option(
                                        brand.getId(),
                                        brand.getName(),
                                        brand.isActive()
                                )
                        )
                        .toList();

        return new ProductOptionsResponse(
                categories,
                brands,
                List.of(ProductUnit.values())
        );
    }


    // Create Product

    @Transactional
    public ProductResponse createProduct(

            Jwt jwt,

            ProductRequest request

    ) {

        AppUser user = requireManager(jwt);

        Product product = new Product();

        product.setShop(user.getShop());

        product.setActive(true);

        applyRequest(product, request);

        return saveProduct(product);
    }


    // Update Product

    @Transactional
    public ProductResponse updateProduct(

            Jwt jwt,

            Long id,

            ProductRequest request

    ) {

        AppUser user = requireManager(jwt);

        Product product = findProduct(
                id,
                user.getShop().getId()
        );

        if (product.getUnit() != request.unit()) {

            throw new BadRequestException(
                    "Product unit cannot be changed"
            );
        }

        applyRequest(product, request);

        return saveProduct(product);
    }


    // Update Product Status

    @Transactional
    public ProductResponse updateStatus(

            Jwt jwt,

            Long id,

            ProductStatusRequest request

    ) {

        AppUser user = requireManager(jwt);

        Product product = findProduct(
                id,
                user.getShop().getId()
        );

        if (request.active()) {

            if (!product.getCategory().isActive()) {

                throw new BadRequestException(
                        "Product category is inactive"
                );
            }

            if (product.getBrand() != null
                    && !product.getBrand().isActive()) {

                throw new BadRequestException(
                        "Product brand is inactive"
                );
            }
        }

        product.setActive(request.active());

        return saveProduct(product);
    }


    // Map Request To Entity

    private void applyRequest(
            Product product,
            ProductRequest request
    ) {

        Long shopId = product.getShop().getId();

        validatePrices(request);

        String sku = request.sku()
                .trim()
                .toUpperCase(Locale.ROOT);

        String barcode = normalize(request.barcode());

        validateUniqueValues(
                shopId,
                product.getId(),
                sku,
                barcode
        );

        Category category = categoryRepository

                .findByIdAndShop_Id(
                        request.categoryId(),
                        shopId
                )

                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Category not found"
                        )
                );

        boolean categoryChanged =
                product.getCategory() == null
                        || !Objects.equals(
                        product.getCategory().getId(),
                        category.getId()
                );

        if (categoryChanged && !category.isActive()) {

            throw new BadRequestException(
                    "Cannot assign an inactive category"
            );
        }

        Brand brand = null;

        if (request.brandId() != null) {

            brand = brandRepository

                    .findByIdAndShop_Id(
                            request.brandId(),
                            shopId
                    )

                    .orElseThrow(() ->
                            new ResourceNotFoundException(
                                    "Brand not found"
                            )
                    );

            boolean brandChanged =
                    product.getBrand() == null
                            || !Objects.equals(
                            product.getBrand().getId(),
                            brand.getId()
                    );

            if (brandChanged && !brand.isActive()) {

                throw new BadRequestException(
                        "Cannot assign an inactive brand"
                );
            }
        }

        product.setName(request.name().trim());

        product.setSku(sku);

        product.setBarcode(barcode);

        product.setModelNumber(
                normalize(request.modelNumber())
        );

        product.setDescription(
                normalize(request.description())
        );

        product.setCategory(category);

        product.setBrand(brand);

        product.setHsnCode(
                normalize(request.hsnCode())
        );

        product.setGstRate(request.gstRate());

        product.setPurchasePrice(request.purchasePrice());

        product.setRetailPrice(request.retailPrice());

        product.setWholesalePrice(request.wholesalePrice());

        product.setMrp(request.mrp());

        product.setUnit(request.unit());

        product.setLowStockLimit(request.lowStockLimit());

        product.setWarrantyMonths(request.warrantyMonths());
    }


    // Validate Business Pricing Rules

    private void validatePrices(ProductRequest request) {

        if (
                request.wholesalePrice()
                        .compareTo(request.retailPrice()) > 0
        ) {

            throw new BadRequestException(
                    "Wholesale price cannot exceed retail price"
            );
        }

        if (
                request.retailPrice()
                        .compareTo(request.mrp()) > 0
        ) {

            throw new BadRequestException(
                    "Retail price cannot exceed MRP"
            );
        }
    }


    // Validate SKU And Barcode

    private void validateUniqueValues(

            Long shopId,

            Long productId,

            String sku,

            String barcode

    ) {

        boolean duplicateSku = productId == null

                ? productRepository
                .existsByShop_IdAndSkuIgnoreCase(
                        shopId,
                        sku
                )

                : productRepository
                .existsByShop_IdAndSkuIgnoreCaseAndIdNot(
                        shopId,
                        sku,
                        productId
                );

        if (duplicateSku) {

            throw new ConflictException(
                    "Product SKU already exists"
            );
        }

        if (barcode == null) {
            return;
        }

        boolean duplicateBarcode = productId == null

                ? productRepository
                .existsByShop_IdAndBarcodeIgnoreCase(
                        shopId,
                        barcode
                )

                : productRepository
                .existsByShop_IdAndBarcodeIgnoreCaseAndIdNot(
                        shopId,
                        barcode,
                        productId
                );

        if (duplicateBarcode) {

            throw new ConflictException(
                    "Product barcode already exists"
            );
        }
    }


    // Save Product

    private ProductResponse saveProduct(Product product) {

        try {

            Product savedProduct =
                    productRepository.saveAndFlush(product);

            return toResponse(savedProduct, true);

        } catch (DataIntegrityViolationException ex) {

            throw new ConflictException(
                    "Product conflicts with existing data"
            );
        }
    }


    // Tenant-Specific Product Retrieval

    private Product findProduct(
            Long id,
            Long shopId
    ) {

        return productRepository

                .findByIdAndShop_Id(id, shopId)

                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Product not found"
                        )
                );
    }


    // Read Permission

    private AppUser requireReader(Jwt jwt) {

        AppUser user =
                currentUserAccessService.requireActiveUser(jwt);

        if (
                user.getRole() != Role.SHOP_ADMIN
                        && user.getRole() != Role.MANAGER
                        && user.getRole() != Role.STAFF
        ) {

            throw new AccessDeniedException(
                    "You do not have permission to view products"
            );
        }

        return user;
    }


    // Write Permission

    private AppUser requireManager(Jwt jwt) {

        AppUser user = requireReader(jwt);

        if (user.getRole() == Role.STAFF) {

            throw new AccessDeniedException(
                    "You do not have permission to modify products"
            );
        }

        return user;
    }


    // Entity To DTO

    private ProductResponse toResponse(
            Product product,
            boolean showPurchasePrice
    ) {

        Brand brand = product.getBrand();

        return new ProductResponse(

                product.getId(),

                product.getName(),

                product.getSku(),

                product.getBarcode(),

                product.getModelNumber(),

                product.getDescription(),

                product.getCategory().getId(),

                product.getCategory().getName(),

                brand == null ? null : brand.getId(),

                brand == null ? null : brand.getName(),

                product.getHsnCode(),

                product.getGstRate(),

                showPurchasePrice
                        ? product.getPurchasePrice()
                        : null,

                product.getRetailPrice(),

                product.getWholesalePrice(),

                product.getMrp(),

                product.getUnit(),

                product.getLowStockLimit(),

                product.getWarrantyMonths(),

                product.isActive(),

                product.getCreatedAt(),

                product.getUpdatedAt()

        );
    }


    private String normalize(String value) {

        if (value == null || value.isBlank()) {
            return null;
        }

        return value.trim();
    }

}