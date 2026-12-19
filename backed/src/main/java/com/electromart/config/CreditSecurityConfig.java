package com.electromart.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;

import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;

import org.springframework.security.config.http.SessionCreationPolicy;

import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;

import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class CreditSecurityConfig {

    @Bean
    @Order(4)
    SecurityFilterChain creditChain(
            HttpSecurity http,
            JwtAuthenticationConverter converter
    ) throws Exception {

        String base = "/api/v1/credit";

        String[] roles = {
                "SHOP_ADMIN",
                "MANAGER",
                "ACCOUNTANT"
        };

        return http

                .securityMatcher(
                        base,
                        base + "/**"
                )

                .cors(Customizer.withDefaults())

                .csrf(AbstractHttpConfigurer::disable)

                .sessionManagement(session ->
                        session.sessionCreationPolicy(
                                SessionCreationPolicy.STATELESS
                        )
                )

                .authorizeHttpRequests(auth -> auth

                        .requestMatchers(
                                HttpMethod.GET,
                                base,
                                base + "/*"
                        )
                        .hasAnyRole(roles)

                        .requestMatchers(
                                HttpMethod.POST,
                                base + "/*/payments"
                        )
                        .hasAnyRole(roles)

                        .anyRequest()
                        .denyAll()
                )

                .oauth2ResourceServer(oauth ->
                        oauth.jwt(jwt ->
                                jwt.jwtAuthenticationConverter(
                                        converter
                                )
                        )
                )

                .build();
    }
}