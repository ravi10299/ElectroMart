package com.electromart.config;

import java.util.regex.Pattern;
import jakarta.servlet.http.HttpServletRequest;
import com.electromart.auth.web.AuthBoundaryFilter;

/** The same exact catalogue route allowlist drives authorization and CSRF exemptions. */
public final class CatalogRoutes {
    private static final Pattern PATH = Pattern.compile(
            "^/api/v1/(products|categories|brands|units|tax-rates)(?:/([1-9][0-9]{0,18})(/deactivate)?)?$");

    private CatalogRoutes() { }

    public static String permission(HttpServletRequest request) {
        var path = PATH.matcher(AuthBoundaryFilter.path(request));
        if (!path.matches()) return null;
        String resource = path.group(1);
        boolean entity = path.group(2) != null;
        boolean deactivate = path.group(3) != null;
        return switch (request.getMethod()) {
            case "GET" -> !deactivate ? resource + ":read" : null;
            case "POST" -> (!entity || deactivate) ? resource + ":write" : null;
            case "PUT" -> entity && !deactivate ? resource + ":write" : null;
            default -> null;
        };
    }

    public static boolean write(HttpServletRequest request) {
        String permission = permission(request);
        return permission != null && permission.endsWith(":write");
    }
}
