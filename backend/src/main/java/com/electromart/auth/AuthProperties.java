package com.electromart.auth;

import java.net.URI;
import java.util.Arrays;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.core.env.Environment;

@ConfigurationProperties("electromart.auth")
public record AuthProperties(String privateKey, String publicKey, String issuer, String audience,
        String allowedOrigin, boolean cookieSecure, List<String> verificationKeys) {
    public AuthProperties {
        verificationKeys = verificationKeys == null ? List.of() : List.copyOf(verificationKeys);
    }

    public void validate(Environment environment) {
        if (blank(privateKey) || blank(publicKey) || blank(issuer) || blank(audience) || blank(allowedOrigin)) {
            throw new IllegalStateException("Authentication keys, issuer, audience and origin are required.");
        }
        try {
            URI value = URI.create(allowedOrigin);
            if (!URI.create(issuer).isAbsolute() || value.getHost() == null || value.getUserInfo() != null
                    || value.getRawQuery() != null || value.getRawFragment() != null
                    || (value.getPath() != null && !value.getPath().isEmpty())
                    || !("https".equals(value.getScheme()) || "http".equals(value.getScheme()))) {
                throw new IllegalArgumentException();
            }
            boolean local = Arrays.asList(environment.getActiveProfiles()).contains("local");
            if (!cookieSecure && (!local || !"127.0.0.1".equals(environment.getProperty("server.address"))
                    || !"http".equals(value.getScheme())
                    || !("localhost".equals(value.getHost()) || "127.0.0.1".equals(value.getHost())))) {
                throw new IllegalArgumentException();
            }
            if (cookieSecure && !"https".equals(value.getScheme())) throw new IllegalArgumentException();
            origin(allowedOrigin);
        }
        catch (IllegalArgumentException ex) {
            throw new IllegalStateException("Authentication transport configuration is invalid.");
        }
    }

    public static String origin(String input) {
        URI value = URI.create(input);
        String scheme = value.getScheme();
        String host = value.getHost();
        if (host == null || value.getUserInfo() != null || value.getRawFragment() != null
                || !("http".equals(scheme) || "https".equals(scheme))) throw new IllegalArgumentException();
        int port = value.getPort() < 0 ? ("https".equals(scheme) ? 443 : 80) : value.getPort();
        if (port < 1 || port > 65535) throw new IllegalArgumentException();
        return scheme + "://" + host.toLowerCase(java.util.Locale.ROOT) + ":" + port;
    }

    private static boolean blank(String value) { return value == null || value.isBlank(); }
}
