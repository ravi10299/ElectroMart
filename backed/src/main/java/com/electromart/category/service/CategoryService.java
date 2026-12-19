package com.electromart.category.service;

import com.electromart.category.dto.CategoryRequest;
import com.electromart.category.dto.CategoryResponse;
import com.electromart.category.dto.CategoryStatusRequest;

import com.electromart.category.entity.Category;
import com.electromart.category.repository.CategoryRepository;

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
public class CategoryService {

    private final CategoryRepository categoryRepository;

    private final CurrentUserAccessService currentUserAccessService;


    // Get Categories

    @Transactional(readOnly = true)
    public PageResponse<CategoryResponse> getCategories(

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

        Page<Category> categories =
                categoryRepository
                        .findAllByShop_IdAndNameContainingIgnoreCase(

                                user.getShop().getId(),

                                keyword,

                                pageable

                        );

        return PageResponse.from(
                categories.map(this::toResponse)
        );

    }


    // Create Category

    @Transactional
    public CategoryResponse createCategory(

            Jwt jwt,

            CategoryRequest request

    ) {

        AppUser user = requireAuthorizedUser(jwt);

        Long shopId = user.getShop().getId();

        String name = request.name().trim();

        if (categoryRepository
                .existsByShop_IdAndNameIgnoreCase(
                        shopId,
                        name
                )) {

            throw new ConflictException(
                    "Category name already exists"
            );

        }

        Category category = new Category();

        category.setShop(user.getShop());

        category.setName(name);

        category.setDescription(
                normalize(request.description())
        );

        category.setActive(true);

        return saveCategory(category);

    }


    // Update Category

    @Transactional
    public CategoryResponse updateCategory(

            Jwt jwt,

            Long categoryId,

            CategoryRequest request

    ) {

        AppUser user = requireAuthorizedUser(jwt);

        Long shopId = user.getShop().getId();

        Category category =
                findCategory(categoryId, shopId);

        String name = request.name().trim();

        if (categoryRepository
                .existsByShop_IdAndNameIgnoreCaseAndIdNot(

                        shopId,

                        name,

                        categoryId

                )) {

            throw new ConflictException(
                    "Category name already exists"
            );

        }

        category.setName(name);

        category.setDescription(
                normalize(request.description())
        );

        return saveCategory(category);

    }


    // Activate or Deactivate Category

    @Transactional
    public CategoryResponse updateStatus(

            Jwt jwt,

            Long categoryId,

            CategoryStatusRequest request

    ) {

        AppUser user = requireAuthorizedUser(jwt);

        Category category = findCategory(

                categoryId,

                user.getShop().getId()

        );

        category.setActive(request.active());

        return saveCategory(category);

    }


    // Save and Handle Database Constraints

    private CategoryResponse saveCategory(
            Category category
    ) {

        try {

            Category savedCategory =
                    categoryRepository.saveAndFlush(category);

            return toResponse(savedCategory);

        } catch (DataIntegrityViolationException ex) {

            throw new ConflictException(
                    "Category conflicts with existing data"
            );

        }

    }


    // Find Category Within Current Shop

    private Category findCategory(

            Long categoryId,

            Long shopId

    ) {

        return categoryRepository
                .findByIdAndShop_Id(
                        categoryId,
                        shopId
                )
                .orElseThrow(() ->

                        new ResourceNotFoundException(
                                "Category not found"
                        )

                );

    }


    // Verify Current Database Role

    private AppUser requireAuthorizedUser(Jwt jwt) {

        AppUser user =
                currentUserAccessService.requireActiveUser(jwt);

        if (user.getRole() != Role.SHOP_ADMIN &&
                user.getRole() != Role.MANAGER) {

            throw new AccessDeniedException(
                    "You do not have permission to manage categories"
            );

        }

        return user;

    }


    // Entity to DTO Mapping

    private CategoryResponse toResponse(
            Category category
    ) {

        return new CategoryResponse(

                category.getId(),

                category.getName(),

                category.getDescription(),

                category.isActive(),

                category.getCreatedAt(),

                category.getUpdatedAt()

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