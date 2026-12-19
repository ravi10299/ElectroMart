package com.electromart.config;

import com.electromart.auth.controller.BrowserSessionController;
import jakarta.servlet.http.Cookie;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import java.util.List;

@Configuration
public class BrowserSessionSecurityConfig {

    @Bean
    @Order(-10)
    SecurityFilterChain browserSessionChain(
            HttpSecurity http,
            JwtAuthenticationConverter jwtConverter,
            @Value("${electromart.frontend-origin:http://localhost:4200}") String origin)
            throws Exception {

        String path = BrowserSessionController.PATH;
        var cors = new CorsConfiguration();
        cors.setAllowedOrigins(List.of(origin));
        cors.setAllowedMethods(List.of("GET", "POST", "DELETE", "OPTIONS"));
        cors.setAllowedHeaders(List.of("Authorization", "Content-Type", BrowserSessionController.TAB));
        cors.setAllowCredentials(true);

        // This chain serves only the browser session endpoint.
        // Each state-changing call requires the custom tab header and the configured origin.
        return http.securityMatcher(path)
                .cors(c -> c.configurationSource(req -> cors))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(c -> c.ignoringRequestMatchers(path))
                .authorizeHttpRequests(a -> a
                        .requestMatchers(HttpMethod.OPTIONS, path).permitAll()
                        .requestMatchers(HttpMethod.DELETE, path).permitAll()
                        .requestMatchers(HttpMethod.GET, path).authenticated()
                        .requestMatchers(HttpMethod.POST, path).authenticated()
                        .anyRequest().denyAll())
                .oauth2ResourceServer(o -> o.authenticationConverter(sessionConverter())
                        .jwt(j -> j.jwtAuthenticationConverter(jwtConverter)))
                .build();
    }

    static BearerTokenAuthenticationConverter sessionConverter() {
        var header = new DefaultBearerTokenResolver();
        var converter = new BearerTokenAuthenticationConverter();
        converter.setBearerTokenResolver(req -> {
            if ("POST".equals(req.getMethod())) return header.resolve(req);
            if (!"GET".equals(req.getMethod())) return null;
            String name = BrowserSessionController.cookieName(req.getHeader(BrowserSessionController.TAB));
            if (name == null || req.getCookies() == null) return null;
            for (Cookie cookie : req.getCookies()) {
                if (name.equals(cookie.getName())) return cookie.getValue();
            }
            return null;
        });
        return converter;
    }
}