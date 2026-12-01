package com.electromart.config;

import java.util.regex.Pattern;
import jakarta.servlet.http.HttpServletRequest;
import com.electromart.auth.web.AuthBoundaryFilter;

/** The same exact catalogue/trade allowlist drives authorization and body/CSRF boundaries. */
public final class CatalogRoutes {
    private static final Pattern PATH = Pattern.compile(
            "^/api/v1/(products|categories|brands|units|tax-rates)(?:/([1-9][0-9]{0,18})(/deactivate)?)?$");
    private static final Pattern TRADE = Pattern.compile(
            "^/api/v1/products/[1-9][0-9]{0,18}/(selling-details|prices|prices/history|barcodes|barcodes/[1-9][0-9]{0,18}/deactivate)$");

    private CatalogRoutes() { }

    public static String permission(HttpServletRequest request) {
        String requestPath = AuthBoundaryFilter.path(request);
        if ("/api/v1/suppliers".equals(requestPath)) {
            return switch (request.getMethod()) {
                case "GET" -> "suppliers:read";
                case "POST" -> "suppliers:write";
                default -> null;
            };
        }
        if (requestPath.matches("^/api/v1/suppliers/[1-9][0-9]{0,18}$")) {
            return switch (request.getMethod()) {
                case "GET" -> "suppliers:read";
                case "PUT" -> "suppliers:write";
                default -> null;
            };
        }
        if (requestPath.matches("^/api/v1/suppliers/[1-9][0-9]{0,18}/deactivate$")) {
            return "POST".equals(request.getMethod()) ? "suppliers:write" : null;
        }
        if ("/api/v1/purchases/receipts".equals(requestPath)) {
            return switch (request.getMethod()) {
                case "GET" -> "purchases:read";
                case "POST" -> "purchases:post";
                default -> null;
            };
        }
        if (requestPath.matches("^/api/v1/purchases/receipts/[1-9][0-9]{0,18}$")) {
            return "GET".equals(request.getMethod()) ? "purchases:read" : null;
        }
        if ("/api/v1/inventory/balances".equals(requestPath) || "/api/v1/inventory/movements".equals(requestPath)) {
            return "GET".equals(request.getMethod()) ? "inventory:read" : null;
        }
        if ("/api/v1/inventory/adjustments".equals(requestPath)) {
            return "POST".equals(request.getMethod()) ? "inventory:adjust" : null;
        }
        if ("/api/v1/barcodes/lookup".equals(requestPath)) {
            return "GET".equals(request.getMethod()) ? "products:read" : null;
        }
        var trade = TRADE.matcher(requestPath);
        if (trade.matches()) {
            String operation = trade.group(1);
            return switch (request.getMethod()) {
                case "GET" -> switch (operation) {
                    case "selling-details", "barcodes" -> "products:read";
                    case "prices/history" -> "products:write";
                    default -> null;
                };
                case "PUT" -> "prices".equals(operation) ? "products:write" : null;
                case "POST" -> ("barcodes".equals(operation) || operation.endsWith("/deactivate"))
                        ? "products:write" : null;
                default -> null;
            };
        }
        var path = PATH.matcher(requestPath);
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
        if (!"POST".equals(request.getMethod()) && !"PUT".equals(request.getMethod())) return false;
        String permission = permission(request);
        return permission != null && (permission.endsWith(":write") || (permission.equals("inventory:adjust") || permission.equals("purchases:post")));
    }
}
