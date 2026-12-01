package com.electromart.config;

import java.time.Clock;
import java.util.Set;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.catalina.session.StandardManager;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.NullSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.security.web.csrf.InvalidCsrfTokenException;
import org.springframework.security.web.csrf.MissingCsrfTokenException;
import org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler;
import org.springframework.security.web.savedrequest.NullRequestCache;
import tools.jackson.databind.ObjectMapper;
import com.electromart.auth.AuthFailure;
import com.electromart.auth.AuthOperations;
import com.electromart.auth.AuthProperties;
import com.electromart.auth.AuthRateLimiter;
import com.electromart.auth.JwtTokenService;
import com.electromart.auth.web.AuthBoundaryFilter;
import com.electromart.auth.web.AuthCookies;
import com.electromart.auth.web.AuthHttp;

@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableConfigurationProperties(AuthProperties.class)
public class SecurityConfig {
    @Bean
    JwtTokenService jwtTokenService(AuthProperties properties, AuthOperations operations, Clock clock, Environment environment) {
        properties.validate(environment);
        return new JwtTokenService(properties, operations, clock);
    }
    @Bean AuthHttp authHttp(ObjectMapper mapper, Clock clock) { return new AuthHttp(mapper, clock); }
    @Bean AuthCookies authCookies(AuthProperties properties, Clock clock) { return new AuthCookies(properties, clock); }

    @Bean
    WebServerFactoryCustomizer<TomcatServletWebServerFactory> csrfSessionBound() {
        return factory -> factory.addContextCustomizers(context -> {
            StandardManager manager = new StandardManager();
            manager.setMaxActiveSessions(1024);
            manager.setPathname(null); // CSRF-only sessions never persist to disk across restart.
            context.setManager(manager);
        });
    }

    @Bean
    CsrfTokenRepository csrfTokenRepository() {
        HttpSessionCsrfTokenRepository delegate = new HttpSessionCsrfTokenRepository();
        delegate.setHeaderName("X-CSRF-Token");
        return new CsrfTokenRepository() {
            @Override public CsrfToken generateToken(HttpServletRequest request) { return delegate.generateToken(request); }
            @Override public CsrfToken loadToken(HttpServletRequest request) { return delegate.loadToken(request); }
            @Override public void saveToken(CsrfToken token, HttpServletRequest request, HttpServletResponse response) {
                // Invalid unsafe requests must not allocate CSRF sessions. Only the rate-limited bootstrap does.
                if (token == null || ("GET".equals(request.getMethod())
                        && "/api/v1/auth/csrf".equals(AuthBoundaryFilter.path(request)))) {
                    delegate.saveToken(token, request, response);
                }
            }
        };
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity security, JwtTokenService tokens, AuthProperties properties,
            AuthRateLimiter limits, AuthHttp http, CsrfTokenRepository csrfRepository) throws Exception {
        DefaultBearerTokenResolver resolver = new DefaultBearerTokenResolver();
        Set<String> bearerPosts = Set.of("/api/v1/auth/logout-all", "/api/v1/auth/change-password");
        return security
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(HttpMethod.GET, "/actuator/health", "/api/v1/auth/csrf").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/login", "/api/v1/auth/refresh", "/api/v1/auth/logout").permitAll()
                        // Exact guest read routes only; management and other API paths stay denied.
                        .requestMatchers(HttpMethod.GET, "/api/v1/storefront/categories",
                                "/api/v1/storefront/products", "/api/v1/storefront/products/{slug}").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/auth/me").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/logout-all", "/api/v1/auth/change-password").authenticated()
                        .requestMatchers(request -> StorefrontRoutes.permission(request) != null)
                        .access((authentication, context) -> {
                            var actor = authentication.get();
                            String permission = StorefrontRoutes.permission(context.getRequest());
                            return new AuthorizationDecision(actor != null && actor.isAuthenticated()
                                    && actor.getAuthorities().stream().anyMatch(grant ->
                                        grant.getAuthority().equals(permission)));
                        })
                        .requestMatchers(request -> CatalogRoutes.permission(request) != null)
                        .access((authentication, context) -> {
                            var actor = authentication.get();
                            String permission = CatalogRoutes.permission(context.getRequest());
                            return new AuthorizationDecision(actor != null && actor.isAuthenticated()
                                    && actor.getAuthorities().stream().anyMatch(grant -> grant.getAuthority().equals(permission)));
                        })
                        .anyRequest().denyAll())
                .addFilterBefore(new AuthBoundaryFilter(properties, limits, http), CsrfFilter.class)
                .csrf(csrf -> csrf.csrfTokenRepository(csrfRepository)
                        .csrfTokenRequestHandler(new XorCsrfTokenRequestAttributeHandler())
                        .ignoringRequestMatchers(request -> ("POST".equals(request.getMethod())
                                && bearerPosts.contains(AuthBoundaryFilter.path(request))) || CatalogRoutes.write(request) || StorefrontRoutes.write(request)))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(cache -> cache.requestCache(new NullRequestCache()))
                .securityContext(context -> context.securityContextRepository(new NullSecurityContextRepository()))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .headers(headers -> headers
                        .frameOptions(frame -> frame.deny())
                        .contentSecurityPolicy(csp -> csp.policyDirectives("default-src 'none'; frame-ancestors 'none'; object-src 'none'"))
                        .referrerPolicy(referrer -> referrer.policy(org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER))
                        .permissionsPolicyHeader(policy -> policy.policy("camera=(), microphone=(), geolocation=()")))
                .oauth2ResourceServer(resource -> resource
                        .bearerTokenResolver(request -> {
                            if (AuthBoundaryFilter.publicBearerIgnored(request)) return null;
                            if (java.util.Collections.list(request.getHeaders("Authorization")).size() > 1) {
                                throw new OAuth2AuthenticationException(new OAuth2Error("invalid_token"));
                            }
                            String value = resolver.resolve(request);
                            if (value != null && value.length() > 4096) {
                                throw new OAuth2AuthenticationException(new OAuth2Error("invalid_token"));
                            }
                            return value;
                        })
                        .jwt(jwt -> jwt.decoder(tokens).jwtAuthenticationConverter(decoded -> {
                            try {
                                var principal = tokens.authenticate(decoded);
                                var authorities = principal.permissions().stream().map(SimpleGrantedAuthority::new).toList();
                                return new UsernamePasswordAuthenticationToken(principal, null, authorities);
                            }
                            catch (AuthFailure failure) { throw new AuthAuthenticationFailure(failure); }
                        }))
                        .authenticationEntryPoint((request, response, failure) -> http.error(request, response,
                                failure instanceof AuthAuthenticationFailure auth ? auth.failure : AuthFailure.unauthenticated()))
                        .accessDeniedHandler((request, response, failure) -> http.error(request, response,
                                new AuthFailure(403, "FORBIDDEN", "This operation is not permitted."))))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, failure) -> http.error(request, response, AuthFailure.unauthenticated()))
                        .accessDeniedHandler((request, response, failure) -> http.error(request, response,
                                failure instanceof InvalidCsrfTokenException || failure instanceof MissingCsrfTokenException
                                    ? new AuthFailure(403, "CSRF_INVALID", "A fresh CSRF token is required.")
                                    : new AuthFailure(403, "FORBIDDEN", "This operation is not permitted."))))
                .build();
    }

    private static final class AuthAuthenticationFailure extends AuthenticationException {
        final AuthFailure failure;
        AuthAuthenticationFailure(AuthFailure failure) { super(failure.getMessage()); this.failure = failure; }
    }
}
