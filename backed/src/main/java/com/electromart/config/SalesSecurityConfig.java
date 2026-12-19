package com.electromart.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SalesSecurityConfig {

    @Bean
    @Order(3)
    SecurityFilterChain salesChain(
            HttpSecurity http,
            JwtAuthenticationConverter converter
    ) throws Exception {

        String path = "/api/v1/sales";

        return http

                .securityMatcher(
                        path,
                        path + "/**"
                )

                .cors(Customizer.withDefaults())

                .sessionManagement(session ->
                        session.sessionCreationPolicy(
                                SessionCreationPolicy.STATELESS
                        )
                )

                .authorizeHttpRequests(auth -> auth

                        .requestMatchers(
                                HttpMethod.GET,
                                path,
                                path + "/*"
                        )

                        .hasAnyRole(
                                "SHOP_ADMIN",
                                "MANAGER",
                                "CASHIER",
                                "ACCOUNTANT"
                        )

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