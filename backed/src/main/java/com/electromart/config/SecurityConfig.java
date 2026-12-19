package com.electromart.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import org.springframework.http.HttpMethod;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;

import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;

import org.springframework.security.core.userdetails.UserDetailsService;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;

import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {

        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(

            UserDetailsService userDetailsService,

            PasswordEncoder passwordEncoder

    ) {

        DaoAuthenticationProvider provider =
                new DaoAuthenticationProvider(userDetailsService);

        provider.setPasswordEncoder(passwordEncoder);

        return new ProviderManager(provider);
    }

    @Bean
    public JwtAuthenticationConverter jwtAuthenticationConverter() {

        JwtGrantedAuthoritiesConverter authoritiesConverter =
                new JwtGrantedAuthoritiesConverter();

        authoritiesConverter.setAuthoritiesClaimName("roles");

        authoritiesConverter.setAuthorityPrefix("ROLE_");

        JwtAuthenticationConverter converter =
                new JwtAuthenticationConverter();

        converter.setJwtGrantedAuthoritiesConverter(
                authoritiesConverter
        );

        return converter;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(

            HttpSecurity http,

            JwtAuthenticationConverter jwtConverter

    ) throws Exception {

        http

                .cors(Customizer.withDefaults())

                .csrf(AbstractHttpConfigurer::disable)

                .formLogin(AbstractHttpConfigurer::disable)

                .httpBasic(AbstractHttpConfigurer::disable)

                .sessionManagement(session ->
                        session.sessionCreationPolicy(
                                SessionCreationPolicy.STATELESS
                        )
                )

                .exceptionHandling(exception ->
                        exception.authenticationEntryPoint(
                                new BearerTokenAuthenticationEntryPoint()
                        )
                )

                .authorizeHttpRequests(auth -> auth

                        // Authentication

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/auth/register",
                                "/api/v1/auth/login"
                        ).permitAll()

                        .requestMatchers(
                                HttpMethod.GET,
                                "/actuator/health",
                                "/api/v1/hello",
                                "/api/v1/test-error"
                        ).permitAll()

                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/auth/me"
                        ).authenticated()


                        // Shop Management

                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/shops/me"
                        ).hasRole("SHOP_ADMIN")

                        .requestMatchers(
                                HttpMethod.PUT,
                                "/api/v1/shops/me"
                        ).hasRole("SHOP_ADMIN")


                        // Employee Management

                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/employees"
                        ).hasRole("SHOP_ADMIN")

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/employees"
                        ).hasRole("SHOP_ADMIN")

                        .requestMatchers(
                                HttpMethod.PUT,
                                "/api/v1/employees/*",
                                "/api/v1/employees/*/password"
                        ).hasRole("SHOP_ADMIN")

                        .requestMatchers(
                                HttpMethod.PATCH,
                                "/api/v1/employees/*/status"
                        ).hasRole("SHOP_ADMIN")


                        // Category and Brand Management

                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/categories",
                                "/api/v1/brands"
                        ).hasAnyRole("SHOP_ADMIN", "MANAGER")

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/categories",
                                "/api/v1/brands"
                        ).hasAnyRole("SHOP_ADMIN", "MANAGER")

                        .requestMatchers(
                                HttpMethod.PUT,
                                "/api/v1/categories/*",
                                "/api/v1/brands/*"
                        ).hasAnyRole("SHOP_ADMIN", "MANAGER")

                        .requestMatchers(
                                HttpMethod.PATCH,
                                "/api/v1/categories/*/status",
                                "/api/v1/brands/*/status"
                        ).hasAnyRole("SHOP_ADMIN", "MANAGER")


                        // Product Management

                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/products",
                                "/api/v1/products/options",
                                "/api/v1/products/*"
                        ).hasAnyRole(
                                "SHOP_ADMIN",
                                "MANAGER",
                                "STAFF"
                        )

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/products"
                        ).hasAnyRole("SHOP_ADMIN", "MANAGER")

                        .requestMatchers(
                                HttpMethod.PUT,
                                "/api/v1/products/*"
                        ).hasAnyRole("SHOP_ADMIN", "MANAGER")

                        .requestMatchers(
                                HttpMethod.PATCH,
                                "/api/v1/products/*/status"
                        ).hasAnyRole("SHOP_ADMIN", "MANAGER")


                        // Supplier Management

                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/suppliers",
                                "/api/v1/suppliers/*"
                        ).hasAnyRole("SHOP_ADMIN", "MANAGER")

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/suppliers"
                        ).hasAnyRole("SHOP_ADMIN", "MANAGER")

                        .requestMatchers(
                                HttpMethod.PUT,
                                "/api/v1/suppliers/*"
                        ).hasAnyRole("SHOP_ADMIN", "MANAGER")

                        .requestMatchers(
                                HttpMethod.PATCH,
                                "/api/v1/suppliers/*/status"
                        ).hasAnyRole("SHOP_ADMIN", "MANAGER")


                        // Purchase Management

                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/purchases",
                                "/api/v1/purchases/*"
                        ).hasAnyRole("SHOP_ADMIN", "MANAGER")

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/purchases"
                        ).hasAnyRole("SHOP_ADMIN", "MANAGER")


                        // Inventory Management

                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/inventory",
                                "/api/v1/inventory/summary",
                                "/api/v1/inventory/*/movements"
                        ).hasAnyRole(
                                "SHOP_ADMIN",
                                "MANAGER",
                                "STAFF"
                        )

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/inventory/adjustments"
                        ).hasAnyRole("SHOP_ADMIN", "MANAGER")


                        .anyRequest().denyAll()

                )

                .oauth2ResourceServer(oauth ->
                        oauth.jwt(jwt ->
                                jwt.jwtAuthenticationConverter(
                                        jwtConverter
                                )
                        )
                );

        return http.build();
    }

}