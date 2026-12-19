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

@Configuration(proxyBeanMethods = false)
public class CustomerSecurityConfig {

    private static final String BASE = "/api/v1/customers";

    // Only customer endpoints use this chain. Other requests use the existing SecurityConfig.
    @Bean
    @Order(1)
    SecurityFilterChain customerSecurityFilterChain(
            HttpSecurity http, JwtAuthenticationConverter jwtConverter) throws Exception {
        return http
                .securityMatcher(BASE, BASE + "/**")
                .cors(Customizer.withDefaults())
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, BASE, BASE + "/*")
                        .hasAnyRole("SHOP_ADMIN", "MANAGER", "CASHIER")
                        .requestMatchers(HttpMethod.POST, BASE)
                        .hasAnyRole("SHOP_ADMIN", "MANAGER", "CASHIER")
                        .requestMatchers(HttpMethod.PUT, BASE + "/*")
                        .hasAnyRole("SHOP_ADMIN", "MANAGER")
                        .requestMatchers(HttpMethod.PATCH, BASE + "/*/status")
                        .hasAnyRole("SHOP_ADMIN", "MANAGER")
                        .anyRequest().denyAll())
                .oauth2ResourceServer(oauth ->
                        oauth.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtConverter)))
                .build();
    }
}
