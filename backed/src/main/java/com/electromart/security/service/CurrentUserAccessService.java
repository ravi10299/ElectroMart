package com.electromart.security.service;

import com.electromart.user.entity.AppUser;
import com.electromart.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CurrentUserAccessService {

    private final UserRepository userRepository;

    @Transactional(propagation = Propagation.MANDATORY)
    public AppUser requireActiveUser(Jwt jwt) {

        if (jwt == null) {

            throw new BadCredentialsException(
                    "Authentication is required"
            );
        }

        Long userId;

        try {

            userId = Long.valueOf(jwt.getSubject());

        } catch (NumberFormatException ex) {

            throw new BadCredentialsException(
                    "Invalid token subject"
            );
        }

        AppUser user = userRepository
                .findById(userId)
                .orElseThrow(() ->
                        new BadCredentialsException(
                                "Invalid user"
                        )
                );

        if (!user.isActive() ||
                !user.getShop().isActive()) {

            throw new BadCredentialsException(
                    "Account is unavailable"
            );
        }

        Object shopClaim = jwt.getClaims().get("shopId");

        if (!(shopClaim instanceof Number tokenShopId)
                || tokenShopId.longValue()
                != user.getShop().getId().longValue()) {

            throw new BadCredentialsException(
                    "Invalid shop association"
            );
        }

        return user;
    }

}