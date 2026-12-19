package com.electromart.shop.service;

import com.electromart.security.service.CurrentUserAccessService;

import com.electromart.shop.dto.ShopResponse;
import com.electromart.shop.dto.ShopUpdateRequest;

import com.electromart.shop.entity.Shop;
import com.electromart.shop.mapper.ShopMapper;
import com.electromart.shop.repository.ShopRepository;

import com.electromart.user.entity.AppUser;
import com.electromart.user.enums.Role;

import lombok.RequiredArgsConstructor;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ShopService {

    private final ShopRepository shopRepository;

    private final ShopMapper shopMapper;

    private final CurrentUserAccessService currentUserAccessService;


    // Get current shop information

    @Transactional(readOnly = true)
    public ShopResponse getCurrentShop(Jwt jwt) {

        AppUser user = requireShopAdmin(jwt);

        Shop shop = user.getShop();

        return shopMapper.toResponse(shop);
    }


    // Update current shop information

    @Transactional
    public ShopResponse updateCurrentShop(
            Jwt jwt,
            ShopUpdateRequest request) {

        AppUser user = requireShopAdmin(jwt);

        Shop shop = user.getShop();

        shopMapper.updateEntity(shop, request);

        Shop updatedShop =
                shopRepository.saveAndFlush(shop);

        return shopMapper.toResponse(updatedShop);
    }


    // Verify actual current role from database

    private AppUser requireShopAdmin(Jwt jwt) {

        AppUser user =
                currentUserAccessService.requireActiveUser(jwt);

        if (user.getRole() != Role.SHOP_ADMIN) {

            throw new AccessDeniedException(
                    "Only shop administrators can manage shop settings"
            );
        }

        return user;
    }

}