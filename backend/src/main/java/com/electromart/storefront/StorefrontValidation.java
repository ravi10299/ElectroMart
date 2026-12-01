package com.electromart.storefront;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.util.MultiValueMap;
import tools.jackson.databind.JsonNode;
import com.electromart.auth.AuthFailure;
import com.electromart.catalog.CatalogValidation;
import com.electromart.storefront.StorefrontModels.*;

/** Strict parsing: no arbitrary URLs, unbounded pages, or client-controlled shop/actor. */
public final class StorefrontValidation {
    private static final String ASSET = "^/product-images/[a-z0-9_-]+(/[a-z0-9_-]+)*\\.(webp|png|jpg|jpeg|avif)$";
    private StorefrontValidation() { }

    public static ListingInput listing(JsonNode node, boolean create) {
        object(node, create ? Set.of("productId", "slug", "shortDescription", "description", "featured", "images")
                            : Set.of("slug", "shortDescription", "description", "featured", "published", "images"));
        Long productId = create ? CatalogValidation.positiveId(required(node, "productId")) : null;
        String slug = required(node, "slug");
        if (slug.length() < 3 || slug.length() > 120 || !slug.matches("[a-z0-9]+(-[a-z0-9]+)*")) throw invalid();
        String shortDescription = text(node, "shortDescription", 240, true);
        String description = text(node, "description", 5000, true);
        boolean featured = bool(node, "featured");
        boolean published = !create && bool(node, "published");
        JsonNode items = node.get("images");
        if (items == null || !items.isArray() || items.size() > 8) throw invalid();
        List<ImageInput> images = new ArrayList<>();
        Set<String> paths = new HashSet<>();
        for (JsonNode item : items) {
            object(item, Set.of("assetPath", "altText"));
            String path = required(item, "assetPath");
            if (path.length() > 240 || !path.matches(ASSET) || !paths.add(path)) throw invalid();
            images.add(new ImageInput(path, text(item, "altText", 180, false)));
        }
        if (published && images.isEmpty()) throw invalid();
        return new ListingInput(productId, slug, shortDescription, description, featured,
                published, List.copyOf(images));
    }

    public static Query query(MultiValueMap<String, String> parameters) {
        if (!Set.of("page", "size", "q", "categoryId").containsAll(parameters.keySet())
                || parameters.values().stream().anyMatch(values -> values.size() != 1)) throw invalid();
        int page = integer(parameters.getFirst("page"), 0, 10_000);
        int size = integer(parameters.getFirst("size"), 20, 30);
        String search = parameters.getFirst("q");
        if (search == null) search = "";
        search = search.strip();
        if (search.codePointCount(0, search.length()) > 100 || !clean(search)) throw invalid();
        String cat = parameters.getFirst("categoryId");
        return new Query(page, size, search, cat == null ? null : CatalogValidation.positiveId(cat));
    }

    public static String slug(String value) {
        if (value == null || value.length() < 3 || value.length() > 120
                || !value.matches("[a-z0-9]+(-[a-z0-9]+)*")) throw invalid();
        return value;
    }

    private static void object(JsonNode node, Set<String> fields) {
        if (node == null || !node.isObject() || !fields.containsAll(node.propertyNames())) throw invalid();
    }
    private static String required(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isString()) throw invalid();
        return value.asString();
    }
    private static String text(JsonNode node, String field, int limit, boolean allowEmpty) {
        String value = required(node, field).strip();
        if ((!allowEmpty && value.isEmpty()) || value.codePointCount(0, value.length()) > limit
                || !clean(value)) throw invalid();
        return value;
    }
    private static boolean bool(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isBoolean()) throw invalid();
        return value.asBoolean();
    }
    private static int integer(String raw, int fallback, int max) {
        if (raw == null) return fallback;
        if (!raw.matches("0|[1-9][0-9]{0,5}")) throw invalid();
        int value = Integer.parseInt(raw);
        if (value < (max == 30 ? 1 : 0) || value > max) throw invalid();
        return value;
    }
    private static boolean clean(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isISOControl(c)) return false;
            if (Character.isHighSurrogate(c)) {
                if (++i >= value.length() || !Character.isLowSurrogate(value.charAt(i))) return false;
            } else if (Character.isLowSurrogate(c)) return false;
        }
        return true;
    }
    public static AuthFailure invalid() {
        return new AuthFailure(400, "INVALID_REQUEST", "Check the storefront request fields.");
    }
}
