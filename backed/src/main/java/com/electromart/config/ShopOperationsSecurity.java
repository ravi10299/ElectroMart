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
public class ShopOperationsSecurity {

    @Bean
    @Order(5)
    SecurityFilterChain operationsChain(

            HttpSecurity http,

            JwtAuthenticationConverter converter

    ) throws Exception {

        String returns = "/api/v1/returns";

        String expenses = "/api/v1/expenses";

        String[] managers = {

                "SHOP_ADMIN",

                "MANAGER"
        };

        String[] finance = {

                "SHOP_ADMIN",

                "MANAGER",

                "ACCOUNTANT"
        };

        return http

                .securityMatcher(

                        returns + "/**",

                        expenses,

                        expenses + "/**"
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
                                returns + "/*"
                        )
                        .hasAnyRole(managers)

                        .requestMatchers(

                                HttpMethod.POST,

                                returns + "/*",

                                returns + "/*/preview",

                                expenses + "/*/cancel"
                        )
                        .hasAnyRole(managers)

                        .requestMatchers(
                                HttpMethod.GET,
                                expenses
                        )
                        .hasAnyRole(finance)

                        .requestMatchers(
                                HttpMethod.POST,
                                expenses
                        )
                        .hasAnyRole(finance)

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