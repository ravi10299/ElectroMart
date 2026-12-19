package com.electromart.config;

import org.springframework.context.annotation.*;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class DashboardSecurityConfig {

    @Bean
    @Order(7)
    SecurityFilterChain dashboardChain(
            HttpSecurity http,
            JwtAuthenticationConverter converter
    ) throws Exception {

        String path = "/api/v1/dashboard";

        return http
                .securityMatcher(
                        path,
                        path + "/**"
                )

                .cors(Customizer.withDefaults())

                .sessionManagement(
                        s -> s.sessionCreationPolicy(
                                SessionCreationPolicy.STATELESS
                        )
                )

                .authorizeHttpRequests(
                        a -> a
                                .requestMatchers(
                                        HttpMethod.GET,
                                        path
                                )
                                .hasAnyRole(
                                        "SHOP_ADMIN",
                                        "MANAGER",
                                        "ACCOUNTANT"
                                )
                                .anyRequest()
                                .denyAll()
                )

                .oauth2ResourceServer(
                        o -> o.jwt(
                                j -> j.jwtAuthenticationConverter(
                                        converter
                                )
                        )
                )

                .build();
    }
}