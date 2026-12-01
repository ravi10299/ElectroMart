package com.electromart.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;
import com.electromart.auth.AuthFailure;
import com.electromart.auth.AuthOperations;
import com.electromart.auth.AuthPrincipal;
import com.electromart.auth.AuthRateLimiter;
import com.electromart.auth.JwtTokenService;
import com.electromart.auth.SessionCredentials;
import com.electromart.auth.web.AuthController;
import com.electromart.auth.web.AuthExceptionHandler;

@WebMvcTest(controllers = {AuthController.class, SecurityConfigTest.ProbeController.class},
        excludeAutoConfiguration = UserDetailsServiceAutoConfiguration.class)
@Import({SecurityConfig.class, AuthController.class, AuthExceptionHandler.class,
        SecurityConfigTest.ProbeController.class, SecurityConfigTest.TestBeans.class})
@ActiveProfiles("local")
@TestPropertySource(properties = {"electromart.auth.allowed-origin=http://localhost:8080",
        "electromart.auth.cookie-secure=false"})
class SecurityConfigTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @MockitoBean AuthOperations operations;
    @MockitoBean JwtTokenService tokens;
    @MockitoBean AuthRateLimiter limits;
    private AuthPrincipal principal;
    private Jwt decoded;

    @BeforeEach void fixtures() {
        reset(operations, tokens, limits);
        principal = new AuthPrincipal(1, "test_admin", "Test Admin", 1, "ADMIN", List.of("users:read"),
                false, 0, UUID.randomUUID().toString(), Instant.now().plusSeconds(604800));
        decoded = Jwt.withTokenValue("test-access").header("alg", "RS256").claim("sub", "1").build();
        when(tokens.decode("test-access")).thenReturn(decoded);
        when(tokens.authenticate(decoded)).thenReturn(principal);
    }

    @Test void healthIsExactPublicRouteAndDoesNotCreateSession() throws Exception {
        var result = mvc.perform(get("/actuator/health")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(header().string("Cache-Control", "no-store")).andReturn();
        assertThat(result.getRequest().getSession(false)).isNull();
        mvc.perform(head("/actuator/health")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/health/liveness")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
    }

    @Test void csrfBootstrapCreatesOnlyCsrfContext() throws Exception {
        CsrfContext csrf = csrf();
        assertThat(csrf.token()).isNotBlank();
        assertThat(csrf.session().getAttribute("SPRING_SECURITY_CONTEXT")).isNull();
        assertThat(csrf.session().getAttributeNames().asIterator()).toIterable().hasSize(1);
        verifyNoInteractions(operations, tokens);
    }

    @Test void cookiePostRequiresBothExistingCsrfAndOriginBeforeCredentials() throws Exception {
        mvc.perform(post("/api/v1/auth/login").header("Origin", "http://localhost:8080")
                        .contentType(MediaType.APPLICATION_JSON).content(loginBody()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        CsrfContext csrf = csrf();
        mvc.perform(post("/api/v1/auth/login").session(csrf.session()).header("X-CSRF-Token", csrf.token())
                        .contentType(MediaType.APPLICATION_JSON).content(loginBody()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ORIGIN_INVALID"));
        verifyNoInteractions(operations, tokens);
    }

    @Test void malformedCsrfDoesNotReachCredentialService() throws Exception {
        CsrfContext csrf = csrf();
        mvc.perform(post("/api/v1/auth/login").session(csrf.session()).header("Origin", "http://localhost:8080")
                        .header("X-CSRF-Token", "incorrect").contentType(MediaType.APPLICATION_JSON).content(loginBody()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        verifyNoInteractions(operations, tokens);
    }

    @Test void originMatchingRejectsSuffixesNullAndCrossSiteMetadata() throws Exception {
        CsrfContext csrf = csrf();
        for (String origin : List.of("http://localhost:8080.attacker.test", "null", "http://localhost:8081")) {
            mvc.perform(post("/api/v1/auth/login").session(csrf.session()).header("Origin", origin)
                            .header("X-CSRF-Token", csrf.token()).contentType(MediaType.APPLICATION_JSON).content(loginBody()))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ORIGIN_INVALID"));
        }
        mvc.perform(post("/api/v1/auth/login").session(csrf.session()).header("Origin", "http://localhost:8080")
                        .header("Sec-Fetch-Site", "cross-site").header("X-CSRF-Token", csrf.token())
                        .contentType(MediaType.APPLICATION_JSON).content(loginBody()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ORIGIN_INVALID"));
        verifyNoInteractions(operations, tokens);
    }

    @Test void logoutAcceptsRefererFallbackAndIgnoresExpiredBearer() throws Exception {
        CsrfContext csrf = csrf();
        var result = mvc.perform(post("/api/v1/auth/logout").session(csrf.session())
                        .header("Referer", "http://localhost:8080/screen").header("X-CSRF-Token", csrf.token())
                        .header("Authorization", "Bearer expired-token"))
                .andExpect(status().isOk()).andReturn();
        assertThat(csrf.session().isInvalid()).isTrue();
        assertThat(result.getResponse().getHeaders("Set-Cookie")).hasSize(2).allSatisfy(value ->
                assertThat(value).contains("Max-Age=0", "HttpOnly", "SameSite=Strict", "Path=/api/v1/auth"));
        verifyNoInteractions(tokens);
    }

    @Test void successfulLoginReturnsAccessOnlyAndInvalidatesCsrf() throws Exception {
        CsrfContext csrf = csrf();
        when(operations.login(eq("test_admin"), eq("fixture-passphrase-only"), any(), anyString()))
                .thenReturn(new SessionCredentials(principal, "fixture-refresh"));
        when(tokens.issue(principal)).thenReturn(new JwtTokenService.AccessToken("fixture-access", "Bearer", 900, Instant.now().plusSeconds(900)));
        var result = mvc.perform(post("/api/v1/auth/login").session(csrf.session())
                        .header("Origin", "http://localhost:8080").header("X-CSRF-Token", csrf.token())
                        .contentType(MediaType.APPLICATION_JSON).content(loginBody()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.data.refreshToken").doesNotExist()).andReturn();
        assertThat(result.getResponse().getContentAsString()).doesNotContain("fixture-refresh", "fixture-passphrase-only");
        assertThat(result.getResponse().getHeaders("Set-Cookie")).anySatisfy(value -> assertThat(value)
                .startsWith("refresh_token=").contains("HttpOnly", "SameSite=Strict", "Path=/api/v1/auth"));
        assertThat(csrf.session().isInvalid()).isTrue();
    }

    @Test void refreshPreservesCsrfContext() throws Exception {
        CsrfContext csrf = csrf();
        when(operations.refresh(eq("fixture-refresh"), anyString())).thenReturn(new SessionCredentials(principal, "successor-refresh"));
        when(tokens.issue(principal)).thenReturn(new JwtTokenService.AccessToken("successor-access", "Bearer", 900, Instant.now().plusSeconds(900)));
        mvc.perform(post("/api/v1/auth/refresh").session(csrf.session())
                        .cookie(new Cookie("refresh_token", "fixture-refresh")).header("Origin", "http://localhost:8080")
                        .header("X-CSRF-Token", csrf.token()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.refreshToken").doesNotExist());
        assertThat(csrf.session().isInvalid()).isFalse();
    }

    @Test void cookieAloneCannotAuthenticateAndUnassignedOrUnimplementedRoutesStayClosed() throws Exception {
        mvc.perform(get("/api/v1/auth/me").cookie(new Cookie("refresh_token", "fixture-refresh")))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Basic dXNlcjpwYXNz"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer test-access"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.username").value("test_admin"))
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist());
        mvc.perform(get("/api/v1/products").header("Authorization", "Bearer test-access"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(get("/api/v1/sales").header("Authorization", "Bearer test-access"))
                .andExpect(status().isForbidden());
    }

    @Test void logoutAllIsBearerOnlyAndClearsCookiesWithoutCsrf() throws Exception {
        mvc.perform(post("/api/v1/auth/logout-all").cookie(new Cookie("refresh_token", "fixture-refresh")))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/logout-all").header("Authorization", "Bearer test-access"))
                .andExpect(status().isOk()).andExpect(header().exists("Set-Cookie"));
    }

    @Test void unknownLoginFieldsAndOversizedBodyAreRejectedBeforeService() throws Exception {
        CsrfContext csrf = csrf();
        mvc.perform(post("/api/v1/auth/login").session(csrf.session()).header("Origin", "http://localhost:8080")
                        .header("X-CSRF-Token", csrf.token()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"test_admin\",\"password\":\"fixture-passphrase-only\",\"role\":\"ADMIN\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mvc.perform(post("/api/v1/auth/login").session(csrf.session()).header("Origin", "http://localhost:8080")
                        .header("X-CSRF-Token", csrf.token()).contentType(MediaType.APPLICATION_JSON).content("a".repeat(4097)))
                .andExpect(status().isPayloadTooLarge());
        verifyNoInteractions(operations, tokens);
    }

    @Test void authorizationStoreFailureDoesNotFallBackToJwtOnly() throws Exception {
        when(tokens.authenticate(decoded)).thenThrow(AuthFailure.unavailable());
        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer test-access"))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("AUTH_STORE_UNAVAILABLE"))
                .andExpect(jsonPath("$.exception").doesNotExist()).andExpect(jsonPath("$.errors").isEmpty());
    }

    @Test void invalidUnsafeRequestsDoNotAllocateSessions() throws Exception {
        var result = mvc.perform(post("/api/v1/products")).andExpect(status().isUnauthorized()).andReturn();
        assertThat(result.getRequest().getSession(false)).isNull();
    }

    @Test void catalogueWritesUseBearerPermissionAndCannotBeAuthenticatedByCookies() throws Exception {
        var writer = new AuthPrincipal(1, "test_admin", "Test Admin", 1, "ADMIN",
                List.of("categories:write"), false, 0, principal.sessionId(), principal.sessionExpiresAt());
        when(tokens.authenticate(decoded)).thenReturn(writer);
        var accepted = mvc.perform(post("/api/v1/categories").header("Authorization", "Bearer test-access")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk()).andReturn();
        assertThat(accepted.getRequest().getSession(false)).isNull();
        mvc.perform(post("/api/v1/categories").cookie(new Cookie("refresh_token", "fixture-refresh"))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/brands").header("Authorization", "Bearer test-access")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/products/1/barcodes").header("Authorization", "Bearer test-access")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test void catalogueBodyIsBoundedBeforeTokenOrControllerWork() throws Exception {
        mvc.perform(post("/api/v1/categories").header("Authorization", "Bearer test-access")
                        .contentType(MediaType.APPLICATION_JSON).content("x".repeat(32769)))
                .andExpect(status().isPayloadTooLarge());
        verifyNoInteractions(operations, tokens);
    }

    @Test void catalogueNonemptyBodyRequiresExactJsonMediaTypeBeforeAuthentication() throws Exception {
        for (String contentType : List.of("text/plain", "application/problem+json", "application/xml")) {
            mvc.perform(post("/api/v1/categories").header("Authorization", "Bearer test-access")
                            .contentType(contentType).content("{}"))
                    .andExpect(status().isUnsupportedMediaType())
                    .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
        }
        mvc.perform(post("/api/v1/categories").header("Authorization", "Bearer test-access").content("{}"))
                .andExpect(status().isUnsupportedMediaType());
        verifyNoInteractions(operations, tokens);
    }

    @Test void tradeRoutesHaveExactReadAndWritePermissionBoundaries() throws Exception {
        when(tokens.authenticate(decoded)).thenReturn(new AuthPrincipal(1, "test_admin", "Test Admin", 1, "ADMIN",
                List.of("products:read"), false, 0, principal.sessionId(), principal.sessionExpiresAt()));
        for (String route : List.of("/products/1/selling-details", "/products/1/barcodes", "/barcodes/lookup")) {
            mvc.perform(get("/api/v1" + route).header("Authorization", "Bearer test-access"))
                    .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"));
            mvc.perform(get("/api/v1" + route).cookie(new Cookie("refresh_token", "fixture-refresh")))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(get("/api/v1/products/1/prices/history").header("Authorization", "Bearer test-access"))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/products/1/prices").header("Authorization", "Bearer test-access")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        when(tokens.authenticate(decoded)).thenReturn(new AuthPrincipal(1, "test_admin", "Test Admin", 1, "ADMIN",
                List.of("products:read", "products:write"), false, 0, principal.sessionId(), principal.sessionExpiresAt()));
        mvc.perform(get("/api/v1/products/1/prices/history").header("Authorization", "Bearer test-access"))
                .andExpect(status().isOk());
        var priceWrite = mvc.perform(put("/api/v1/products/1/prices").header("Authorization", "Bearer test-access")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk()).andReturn();
        assertThat(priceWrite.getRequest().getSession(false)).isNull();
        for (String route : List.of("/products/1/barcodes", "/products/1/barcodes/2/deactivate")) {
            mvc.perform(post("/api/v1" + route).header("Authorization", "Bearer test-access")
                            .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isOk());
            mvc.perform(post("/api/v1" + route).cookie(new Cookie("refresh_token", "fixture-refresh"))
                            .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isUnauthorized());
        }
        for (String route : List.of("/products/1/prices", "/products/1/barcodes/2", "/products/1/selling-details/extra",
                "/products/01/selling-details", "/barcodes/lookup/extra")) {
            mvc.perform(get("/api/v1" + route).header("Authorization", "Bearer test-access"))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/v1/products/1/prices").header("Authorization", "Bearer test-access"))
                .andExpect(status().isForbidden());
    }

    @Test void allTradeWritesShareJsonAndBodyLimitsBeforeAuthentication() throws Exception {
        mvc.perform(put("/api/v1/products/1/prices").contentType(MediaType.APPLICATION_JSON).content("x".repeat(32769)))
                .andExpect(status().isPayloadTooLarge());
        for (String route : List.of("/products/1/barcodes", "/products/1/barcodes/2/deactivate")) {
            mvc.perform(post("/api/v1" + route).contentType(MediaType.APPLICATION_JSON).content("x".repeat(32769)))
                    .andExpect(status().isPayloadTooLarge());
            mvc.perform(post("/api/v1" + route).contentType("text/plain").content("{}"))
                    .andExpect(status().isUnsupportedMediaType());
        }
        mvc.perform(put("/api/v1/products/1/prices").contentType("text/plain").content("{}"))
                .andExpect(status().isUnsupportedMediaType());
        verifyNoInteractions(operations, tokens);
    }

    private CsrfContext csrf() throws Exception {
        var result = mvc.perform(get("/api/v1/auth/csrf")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.headerName").value("X-CSRF-Token"))
                .andExpect(header().string("Cache-Control", "no-store")).andReturn();
        return new CsrfContext((MockHttpSession) result.getRequest().getSession(false),
                mapper.readTree(result.getResponse().getContentAsString()).path("data").path("token").asText());
    }
    private static String loginBody() { return "{\"username\":\"test_admin\",\"password\":\"fixture-passphrase-only\"}"; }
    private record CsrfContext(MockHttpSession session, String token) { }
    @TestConfiguration static class TestBeans { @Bean Clock clock() { return Clock.systemUTC(); } }
    @RestController static class ProbeController {
        @GetMapping("/actuator/health") Map<String, String> health() { return Map.of("status", "UP"); }
        @GetMapping("/api/v1/products") Map<String, String> business() { return Map.of("probe", "catalogue permission required"); }
        @PostMapping("/api/v1/categories") Map<String, String> catalogueWrite() { return Map.of("probe", "permission checked"); }
        @GetMapping({"/api/v1/products/{id}/selling-details", "/api/v1/products/{id}/barcodes",
                "/api/v1/products/{id}/prices/history", "/api/v1/barcodes/lookup"})
        Map<String, String> tradeRead() { return Map.of("probe", "trade read permission checked"); }
        @PutMapping("/api/v1/products/{id}/prices") Map<String, String> priceWrite() { return Map.of("probe", "trade write permission checked"); }
        @PostMapping({"/api/v1/products/{id}/barcodes", "/api/v1/products/{id}/barcodes/{barcodeId}/deactivate"})
        Map<String, String> barcodeWrite() { return Map.of("probe", "trade write permission checked"); }
    }
}
