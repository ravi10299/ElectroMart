package com.electromart.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(controllers = SecurityConfigTest.ProbeController.class,
        excludeAutoConfiguration = UserDetailsServiceAutoConfiguration.class)
@Import({SecurityConfig.class, SecurityConfigTest.ProbeController.class})
class SecurityConfigTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void healthGetIsPublicAndDoesNotCreateAnAuthenticationSession() throws Exception {
        var result = mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andReturn();

        assertThat(result.getRequest().getSession(false)).isNull();
    }

    @Test
    void healthIsNotAPathOrMethodWildcard() throws Exception {
        mvc.perform(head("/actuator/health")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/health/liveness")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
    }

    @Test
    void businessRequestsReturnSafeJsonWithoutRedirectsOrSavedSessions() throws Exception {
        var result = mvc.perform(get("/api/v1/products"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.correlationId").isString())
                .andExpect(jsonPath("$.timestamp").isString())
                .andExpect(jsonPath("$.errors").isEmpty())
                .andExpect(jsonPath("$.exception").doesNotExist())
                .andExpect(header().doesNotExist("Location"))
                .andExpect(header().doesNotExist("WWW-Authenticate"))
                .andReturn();

        assertThat(result.getRequest().getSession(false)).isNull();
    }

    @Test
    void basicCredentialsAndAnInjectedAdminDoNotOpenBusinessEndpoints() throws Exception {
        mvc.perform(get("/api/v1/products").with(httpBasic("user", "test-only")))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/products").with(user("test-admin").roles("ADMIN")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void unsafeRequestsRemainCsrfProtectedAndCannotBypassDenyAllWithACsrfToken() throws Exception {
        mvc.perform(post("/api/v1/products"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(post("/api/v1/products").with(csrf()))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/products").with(csrf()).with(user("test-admin").roles("ADMIN")))
                .andExpect(status().isForbidden());
    }

    @Test
    void unimplementedLoginCannotCreateAWorkingSession() throws Exception {
        mvc.perform(post("/api/v1/auth/login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"test-user\",\"password\":\"test-only\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().doesNotExist("Set-Cookie"));
    }

    /** Security-boundary fixture only; the real Actuator endpoint is covered by the MySQL integration test. */
    @RestController
    static class ProbeController {

        @GetMapping("/actuator/health")
        Map<String, String> health() {
            return Map.of("status", "UP");
        }

        @GetMapping({"/api/v1/products", "/actuator/env", "/actuator/health/liveness"})
        Map<String, String> protectedRead() {
            return Map.of("unexpected", "This response must remain inaccessible.");
        }

        @PostMapping({"/api/v1/products", "/api/v1/auth/login"})
        Map<String, String> protectedWrite() {
            return Map.of("unexpected", "This response must remain inaccessible.");
        }
    }
}
