package com.electromart.auth;

import java.security.Principal;
import java.time.Instant;
import java.util.List;

public record AuthPrincipal(long userId, String username, String displayName, long shopId,
        String role, List<String> permissions, boolean mustChangePassword,
        long securityVersion, String sessionId, Instant sessionExpiresAt) implements Principal {
    public AuthPrincipal { permissions = List.copyOf(permissions); }
    @Override public String getName() { return username; }
}
