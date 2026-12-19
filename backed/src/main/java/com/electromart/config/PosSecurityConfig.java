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
public class PosSecurityConfig {

    @Bean
    @Order(2)
    SecurityFilterChain posChain(

            HttpSecurity http,

            JwtAuthenticationConverter converter

    ) throws Exception {

        String path = "/api/v1/billing";

        String[] roles = {
                "SHOP_ADMIN",
                "MANAGER",
                "CASHIER"
        };

        return http

                .securityMatcher(path + "/**")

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

                                path + "/products"

                        ).hasAnyRole(roles)

                        .requestMatchers(

                                HttpMethod.POST,

                                path + "/preview",

                                path + "/checkout"

                        ).hasAnyRole(roles)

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