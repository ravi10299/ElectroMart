package com.electromart.auth;

public interface AuthOperations {
    SessionCredentials login(String username, String password, String existingRefresh, String correlationId);
    SessionCredentials refresh(String refreshToken, String correlationId);
    void logout(String refreshToken, String correlationId);
    AuthPrincipal authenticate(long userId, String sessionId, long shopId, long securityVersion);
    void logoutAll(AuthPrincipal principal, String correlationId);
    void changePassword(AuthPrincipal principal, String currentPassword, String newPassword, String correlationId);
}
