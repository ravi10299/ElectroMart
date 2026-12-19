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
public class SupplierPaymentSecurityConfig {
    @Bean
    @Order(9)
    SecurityFilterChain supplierPaymentChain(HttpSecurity http, JwtAuthenticationConverter converter)
            throws Exception {
        String path="/api/v1/supplier-payments";
        String[] roles={"SHOP_ADMIN","ACCOUNTANT"};
        return http.securityMatcher(path,path+"/**")
                .cors(Customizer.withDefaults())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(c -> c.ignoringRequestMatchers(path,path+"/invoices"))
                .authorizeHttpRequests(a -> a
                        .requestMatchers(HttpMethod.GET,path).hasAnyRole(roles)
                        .requestMatchers(HttpMethod.POST,path,path+"/invoices").hasAnyRole(roles)
                        .anyRequest().denyAll())
                .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(converter)))
                .build();
    }
}