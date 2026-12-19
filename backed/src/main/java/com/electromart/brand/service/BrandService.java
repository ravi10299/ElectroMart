package com.electromart.brand.service;

import com.electromart.brand.dto.BrandRequest;
import com.electromart.brand.dto.BrandResponse;
import com.electromart.brand.dto.BrandStatusRequest;

import com.electromart.brand.entity.Brand;
import com.electromart.brand.repository.BrandRepository;

import com.electromart.common.exception.BadRequestException;
import com.electromart.common.exception.ConflictException;
import com.electromart.common.exception.ResourceNotFoundException;

import com.electromart.common.response.PageResponse;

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

@Service
@RequiredArgsConstructor
public class BrandService {

    private final BrandRepository brandRepository;

    private final CurrentUserAccessService currentUserAccessService;


    // Get Brands With Search and Pagination

    @Transactional(readOnly = true)
    public PageResponse<BrandResponse> getBrands(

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

        String keyword =
                search == null ? "" : search.trim();

        if (keyword.length() > 100) {

            throw new BadRequestException(
                    "Search text is too long"
            );

        }

        Pageable pageable = PageRequest.of(

                page,

                size,

                Sort.by(Sort.Direction.DESC, "id")

        );

        Page<Brand> brands =
                brandRepository
                        .findAllByShop_IdAndNameContainingIgnoreCase(

                                user.getShop().getId(),

                                keyword,

                                pageable

                        );

        return PageResponse.from(
                brands.map(this::toResponse)
        );

    }


    // Create Brand

    @Transactional
    public BrandResponse createBrand(

            Jwt jwt,

            BrandRequest request

    ) {

        AppUser user = requireAuthorizedUser(jwt);

        Long shopId = user.getShop().getId();

        String name = request.name().trim();

        if (brandRepository
                .existsByShop_IdAndNameIgnoreCase(
                        shopId,
                        name
                )) {

            throw new ConflictException(
                    "Brand name already exists"
            );

        }

        Brand brand = new Brand();

        brand.setShop(user.getShop());

        brand.setName(name);

        brand.setDescription(
                normalize(request.description())
        );

        brand.setActive(true);

        return saveBrand(brand);

    }


    // Update Brand

    @Transactional
    public BrandResponse updateBrand(

            Jwt jwt,

            Long brandId,

            BrandRequest request

    ) {

        AppUser user = requireAuthorizedUser(jwt);

        Long shopId = user.getShop().getId();

        Brand brand = findBrand(
                brandId,
                shopId
        );

        String name = request.name().trim();

        if (brandRepository
                .existsByShop_IdAndNameIgnoreCaseAndIdNot(

                        shopId,

                        name,

                        brandId

                )) {

            throw new ConflictException(
                    "Brand name already exists"
            );

        }

        brand.setName(name);

        brand.setDescription(
                normalize(request.description())
        );

        return saveBrand(brand);

    }


    // Activate or Deactivate Brand

    @Transactional
    public BrandResponse updateStatus(

            Jwt jwt,

            Long brandId,

            BrandStatusRequest request

    ) {

        AppUser user = requireAuthorizedUser(jwt);

        Brand brand = findBrand(

                brandId,

                user.getShop().getId()

        );

        brand.setActive(request.active());

        return saveBrand(brand);

    }


    // Save Brand

    private BrandResponse saveBrand(Brand brand) {

        try {

            Brand savedBrand =
                    brandRepository.saveAndFlush(brand);

            return toResponse(savedBrand);

        } catch (DataIntegrityViolationException ex) {

            throw new ConflictException(
                    "Brand conflicts with existing data"
            );

        }

    }


    // Find Brand Within Current Shop

    private Brand findBrand(

            Long brandId,

            Long shopId

    ) {

        return brandRepository
                .findByIdAndShop_Id(
                        brandId,
                        shopId
                )
                .orElseThrow(() ->

                        new ResourceNotFoundException(
                                "Brand not found"
                        )

                );

    }


    // Verify Current User Role

    private AppUser requireAuthorizedUser(Jwt jwt) {

        AppUser user =
                currentUserAccessService.requireActiveUser(jwt);

        if (user.getRole() != Role.SHOP_ADMIN &&
                user.getRole() != Role.MANAGER) {

            throw new AccessDeniedException(
                    "You do not have permission to manage brands"
            );

        }

        return user;

    }


    // Convert Entity to Response DTO

    private BrandResponse toResponse(Brand brand) {

        return new BrandResponse(

                brand.getId(),

                brand.getName(),

                brand.getDescription(),

                brand.isActive(),

                brand.getCreatedAt(),

                brand.getUpdatedAt()

        );

    }


    // Normalize Optional Fields

    private String normalize(String value) {

        if (value == null || value.isBlank()) {

            return null;

        }

        return value.trim();

    }

}