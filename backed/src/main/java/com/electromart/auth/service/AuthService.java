package com.electromart.auth.service;

import com.electromart.auth.dto.RegisterRequest;
import com.electromart.auth.dto.RegisterResponse;
import com.electromart.common.exception.ConflictException;

import com.electromart.shop.entity.Shop;
import com.electromart.shop.repository.ShopRepository;

import com.electromart.user.entity.AppUser;
import com.electromart.user.enums.Role;
import com.electromart.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

import com.electromart.auth.dto.LoginRequest;
import com.electromart.auth.dto.LoginResponse;
import com.electromart.auth.dto.CurrentUserResponse;
import com.electromart.security.jwt.JwtService;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final ShopRepository shopRepository;

    private final UserRepository userRepository;

    private final PasswordEncoder passwordEncoder;

    private final AuthenticationManager authenticationManager;

    private final JwtService jwtService;


    private CurrentUserResponse toCurrentUserResponse(AppUser user) {

        return new CurrentUserResponse(

                user.getId(),

                user.getFullName(),

                user.getEmail(),

                user.getRole(),

                user.getShop().getId(),

                user.getShop().getShopCode(),

                user.getShop().getShopName()

        );
    }

    @Transactional
    public RegisterResponse register(RegisterRequest request) {

        String email = request.email()
                .trim()
                .toLowerCase(Locale.ROOT);

        String shopCode = request.shopCode()
                .trim()
                .toUpperCase(Locale.ROOT);

        // 1. Check duplicate email

        if (userRepository.existsByEmailIgnoreCase(email)) {

            throw new ConflictException(
                    "Email is already registered"
            );
        }

        // 2. Check duplicate shop code

        if (shopRepository.existsByShopCode(shopCode)) {

            throw new ConflictException(
                    "Shop code already exists"
            );
        }

        try {

            // 3. Create Shop

            Shop shop = new Shop();

            shop.setShopCode(shopCode);
            shop.setShopName(request.shopName().trim());
            shop.setOwnerName(request.fullName().trim());
            shop.setEmail(email);
            shop.setPhone(request.phone());
            shop.setCity(request.city());
            shop.setState(request.state());
            shop.setActive(true);

            Shop savedShop = shopRepository.save(shop);

            // 4. Create Admin User

            AppUser user = new AppUser();

            user.setShop(savedShop);
            user.setFullName(request.fullName().trim());
            user.setEmail(email);
            user.setPhone(request.phone());

            user.setPasswordHash(
                    passwordEncoder.encode(request.password())
            );

            user.setRole(Role.SHOP_ADMIN);
            user.setActive(true);

            AppUser savedUser = userRepository.saveAndFlush(user);

            // 5. Return Registration Response

            return new RegisterResponse(

                    savedShop.getId(),
                    savedShop.getShopCode(),
                    savedShop.getShopName(),

                    savedUser.getId(),
                    savedUser.getFullName(),
                    savedUser.getEmail(),
                    savedUser.getRole()

            );

        } catch (DataIntegrityViolationException ex) {

            throw new ConflictException(
                    "Registration conflicts with existing data " +
                            "or database constraints"
            );
        }
    }
    @Transactional(readOnly = true)
    public LoginResponse login(LoginRequest request) {

        String email = request.email()
                .trim()
                .toLowerCase(Locale.ROOT);

        Authentication authentication =
                authenticationManager.authenticate(

                        new UsernamePasswordAuthenticationToken(
                                email,
                                request.password()
                        )
                );

        AppUser user = userRepository
                .findByEmailIgnoreCase(authentication.getName())
                .orElseThrow(() ->
                        new BadCredentialsException(
                                "Invalid credentials"
                        )
                );

        if (!user.isActive() || !user.getShop().isActive()) {

            throw new BadCredentialsException(
                    "Invalid credentials"
            );
        }

        String accessToken = jwtService.generateToken(user);

        return new LoginResponse(
                accessToken,
                "Bearer",
                jwtService.getExpiration(),
                toCurrentUserResponse(user)
        );
    }
    @Transactional(readOnly = true)
    public CurrentUserResponse getCurrentUser(String subject) {

        Long userId;

        try {

            userId = Long.valueOf(subject);

        } catch (NumberFormatException ex) {

            throw new BadCredentialsException(
                    "Invalid token subject"
            );
        }

        AppUser user = userRepository.findById(userId)
                .orElseThrow(() ->
                        new BadCredentialsException(
                                "Invalid user"
                        )
                );

        if (!user.isActive() || !user.getShop().isActive()) {

            throw new BadCredentialsException(
                    "Account is unavailable"
            );
        }

        return toCurrentUserResponse(user);
    }
}