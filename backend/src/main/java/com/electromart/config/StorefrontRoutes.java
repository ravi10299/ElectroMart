package com.electromart.config;

import java.util.regex.Pattern;
import jakarta.servlet.http.HttpServletRequest;
import com.electromart.auth.web.AuthBoundaryFilter;

/** Exact management allowlist: public storefront GETs are handled separately. */
public final class StorefrontRoutes {
    private static final String ROOT = "/api/v1/storefront/manage/listings";
    private static final Pattern ENTITY = Pattern.compile("^" + ROOT + "/[1-9][0-9]{0,18}$");
    private StorefrontRoutes() { }

    public static String permission(HttpServletRequest request) {
        String path = AuthBoundaryFilter.path(request);
        String method = request.getMethod();
        if (ROOT.equals(path) && "POST".equals(method)) return "products:write";
        if (ENTITY.matcher(path).matches() && ("GET".equals(method) || "PUT".equals(method))) {
            return "products:write";
        }
        return null;
    }

    public static boolean write(HttpServletRequest request) {
        return ("POST".equals(request.getMethod()) || "PUT".equals(request.getMethod()))
                && permission(request) != null;
    }
}
