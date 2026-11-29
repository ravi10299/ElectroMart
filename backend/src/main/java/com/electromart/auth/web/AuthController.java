package com.electromart.auth.web;

import java.util.List;
import java.util.Map;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.electromart.auth.AuthOperations;
import com.electromart.auth.AuthPrincipal;
import com.electromart.auth.JwtTokenService;
import com.electromart.auth.SessionCredentials;

@RestController
@RequestMapping("/api/v1/auth")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class AuthController {
    private final AuthOperations operations;
    private final JwtTokenService tokens;
    private final AuthCookies cookies;
    private final AuthHttp http;
    public AuthController(AuthOperations operations, JwtTokenService tokens, AuthCookies cookies, AuthHttp http) {
        this.operations = operations; this.tokens = tokens; this.cookies = cookies; this.http = http;
    }
    @GetMapping("/csrf")
    public AuthHttp.SuccessResponse<CsrfResponse> csrf(CsrfToken csrf) {
        return http.success(new CsrfResponse(csrf.getToken(), csrf.getHeaderName()), "CSRF token ready.");
    }
    @PostMapping("/login")
    public AuthHttp.SuccessResponse<JwtTokenService.AccessToken> login(@Valid @RequestBody LoginRequest input,
            HttpServletRequest request, HttpServletResponse response) {
        SessionCredentials credentials = operations.login(input.username(), input.password(),
                cookies.refresh(request, false), http.correlation(request));
        var access = tokens.issue(credentials.principal());
        cookies.refresh(response, credentials.refreshToken(), credentials.principal().sessionExpiresAt());
        cookies.invalidateCsrf(request, response);
        return http.success(access, "Signed in.");
    }
    @PostMapping("/refresh")
    public AuthHttp.SuccessResponse<JwtTokenService.AccessToken> refresh(@RequestBody(required = false) EmptyRequest ignored,
            HttpServletRequest request, HttpServletResponse response) {
        SessionCredentials credentials = operations.refresh(cookies.refresh(request, false), http.correlation(request));
        var access = tokens.issue(credentials.principal());
        cookies.refresh(response, credentials.refreshToken(), credentials.principal().sessionExpiresAt());
        return http.success(access, "Access renewed.");
    }
    @PostMapping("/logout")
    public AuthHttp.SuccessResponse<Map<String, Object>> logout(@RequestBody(required = false) EmptyRequest ignored,
            HttpServletRequest request, HttpServletResponse response) {
        operations.logout(cookies.refresh(request, true), http.correlation(request));
        cookies.clear(request, response);
        return http.success(Map.of(), "Signed out.");
    }
    @GetMapping("/me")
    public AuthHttp.SuccessResponse<UserResponse> me(@AuthenticationPrincipal AuthPrincipal principal) {
        return http.success(new UserResponse(principal.userId(), principal.username(), principal.displayName(),
                principal.role(), principal.permissions(), principal.shopId(), principal.mustChangePassword()), "Current user.");
    }
    @PostMapping("/logout-all")
    public AuthHttp.SuccessResponse<Map<String, Object>> logoutAll(@AuthenticationPrincipal AuthPrincipal principal,
            @RequestBody(required = false) EmptyRequest ignored, HttpServletRequest request, HttpServletResponse response) {
        operations.logoutAll(principal, http.correlation(request));
        cookies.clear(request, response);
        return http.success(Map.of(), "All sessions signed out.");
    }
    @PostMapping("/change-password")
    public AuthHttp.SuccessResponse<Map<String, Object>> changePassword(@AuthenticationPrincipal AuthPrincipal principal,
            @Valid @RequestBody PasswordRequest input, HttpServletRequest request, HttpServletResponse response) {
        operations.changePassword(principal, input.currentPassword(), input.newPassword(), http.correlation(request));
        cookies.clear(request, response);
        return http.success(Map.of(), "Password changed. Sign in again.");
    }
    public record LoginRequest(@NotNull @Size(max = 100) String username, @NotNull @Size(max = 144) String password) {
        @Override public String toString() { return "LoginRequest[redacted]"; }
    }
    public record PasswordRequest(@NotNull @Size(max = 144) String currentPassword,
            @NotNull @Size(max = 144) String newPassword) {
        @Override public String toString() { return "PasswordRequest[redacted]"; }
    }
    public record EmptyRequest() { }
    public record CsrfResponse(String token, String headerName) {
        @Override public String toString() { return "CsrfResponse[redacted]"; }
    }
    public record UserResponse(long id, String username, String displayName, String role,
            List<String> permissions, long shopId, boolean mustChangePassword) { }
}
