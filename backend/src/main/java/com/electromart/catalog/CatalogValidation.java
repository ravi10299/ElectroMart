package com.electromart.catalog;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import org.springframework.util.MultiValueMap;
import tools.jackson.databind.JsonNode;
import com.electromart.auth.AuthFailure;
import com.electromart.catalog.CatalogModels.*;

/** No scalar coercion: IDs and decimals are strings; flags and counts retain their JSON types. */
public final class CatalogValidation {
    private CatalogValidation() { }

    public static NameInput name(JsonNode node) {
        object(node, "name");
        return new NameInput(text(node, "name", 150));
    }
    public static UnitInput unit(JsonNode node) {
        object(node, "code", "name", "fractional");
        JsonNode fractional = node.get("fractional");
        if (fractional == null || !fractional.isBoolean()) throw invalid();
        return new UnitInput(code(node, "code", 30, false), text(node, "name", 100), fractional.asBoolean());
    }
    public static TaxRateInput tax(JsonNode node) {
        object(node, "code", "rate", "effectiveFrom", "effectiveTo");
        String raw = requiredString(node, "rate");
        if (!raw.matches("(?:0|[1-9][0-9]{0,2})(?:\\.[0-9]{1,4})?")) throw invalid();
        BigDecimal rate = new BigDecimal(raw);
        if (rate.compareTo(BigDecimal.valueOf(100)) > 0) throw invalid();
        LocalDate from = date(requiredString(node, "effectiveFrom"));
        String toValue = optionalString(node, "effectiveTo");
        LocalDate to = toValue == null ? null : date(toValue);
        if (to != null && to.isBefore(from)) throw invalid();
        return new TaxRateInput(code(node, "code", 50, false), rate.setScale(4), from, to);
    }
    public static ProductInput product(JsonNode node) {
        object(node, "sku", "name", "categoryId", "brandId", "baseUnitId", "taxRateId", "hsn", "warrantyMonths");
        JsonNode warranty = node.get("warrantyMonths");
        if (warranty == null || !warranty.isIntegralNumber() || !warranty.canConvertToInt()
                || warranty.asInt() < 0 || warranty.asInt() > 1200) throw invalid();
        String brand = optionalString(node, "brandId");
        String hsn = optionalString(node, "hsn");
        hsn = hsn == null ? "" : hsn.strip();
        if (!hsn.matches("[0-9]{0,20}")) throw invalid();
        return new ProductInput(code(node, "sku", 80, true), text(node, "name", 200),
                positiveId(requiredString(node, "categoryId")), brand == null ? null : positiveId(brand),
                positiveId(requiredString(node, "baseUnitId")), positiveId(requiredString(node, "taxRateId")),
                hsn, warranty.asInt());
    }
    public static void empty(JsonNode node) {
        if (node != null) object(node);
    }

    public static Query query(MultiValueMap<String, String> parameters, Set<String> sorts) {
        Set<String> allowed = Set.of("page", "size", "search", "active", "sort");
        if (!allowed.containsAll(parameters.keySet()) || parameters.values().stream().anyMatch(v -> v.size() != 1)) {
            throw invalid();
        }
        int page = integer(parameters.getFirst("page"), 0, 0, 10_000);
        int size = integer(parameters.getFirst("size"), 20, 1, 100);
        String search = parameters.getFirst("search");
        search = search == null ? "" : search.strip();
        if (!wellFormed(search) || search.codePointCount(0, search.length()) > 100) throw invalid();
        String active = parameters.getFirst("active");
        if (active != null && !Set.of("true", "false").contains(active)) throw invalid();
        String sort = parameters.getFirst("sort");
        if (sort == null) sort = "id,desc";
        String[] parts = sort.split(",", -1);
        if (parts.length != 2 || !sorts.contains(parts[0]) || !Set.of("asc", "desc").contains(parts[1])) throw invalid();
        return new Query(page, size, search, active == null ? null : Boolean.valueOf(active),
                parts[0], "asc".equals(parts[1]));
    }
    public static long version(String header) {
        if (header == null) throw new AuthFailure(428, "PRECONDITION_REQUIRED", "Reload the record before changing it.");
        if (!header.matches("\"(?:0|[1-9][0-9]{0,18})\"")) throw invalid();
        try { return Long.parseLong(header.substring(1, header.length() - 1)); }
        catch (NumberFormatException failure) { throw invalid(); }
    }
    public static long positiveId(String value) {
        if (value == null || !value.matches("[1-9][0-9]{0,18}")) throw invalid();
        try { return Long.parseLong(value); }
        catch (NumberFormatException failure) { throw invalid(); }
    }
    public static String like(String value) {
        return "%" + value.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    }
    public static AuthFailure invalid() {
        return new AuthFailure(400, "INVALID_REQUEST", "Check the catalogue fields and request parameters.");
    }

    private static void object(JsonNode node, String... fields) {
        if (node == null || !node.isObject()) throw invalid();
        Set<String> allowed = new HashSet<>(Arrays.asList(fields));
        if (!allowed.containsAll(node.propertyNames())) throw invalid();
    }
    private static String requiredString(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isString()) throw invalid();
        return value.asString();
    }
    private static String optionalString(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) return null;
        if (!value.isString()) throw invalid();
        return value.asString();
    }
    private static String text(JsonNode node, String field, int max) {
        String value = requiredString(node, field).strip();
        if (value.isBlank() || !wellFormed(value) || value.codePointCount(0, value.length()) > max) throw invalid();
        return value;
    }
    private static String code(JsonNode node, String field, int max, boolean slash) {
        String raw = requiredString(node, field).strip();
        if (raw.isEmpty() || raw.length() > max || raw.chars().anyMatch(c -> c > 127)) throw invalid();
        String result = raw.toUpperCase(Locale.ROOT);
        if (!result.matches(slash ? "[A-Z0-9][A-Z0-9._/-]*" : "[A-Z0-9][A-Z0-9._-]*")) throw invalid();
        return result;
    }
    private static LocalDate date(String value) {
        if (!value.matches("[1-9][0-9]{3}-[0-9]{2}-[0-9]{2}")) throw invalid();
        try { return LocalDate.parse(value); }
        catch (DateTimeParseException failure) { throw invalid(); }
    }
    private static int integer(String value, int fallback, int min, int max) {
        if (value == null) return fallback;
        if (!value.matches("0|[1-9][0-9]{0,5}")) throw invalid();
        int result = Integer.parseInt(value);
        if (result < min || result > max) throw invalid();
        return result;
    }
    private static boolean wellFormed(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isISOControl(c)) return false;
            if (Character.isHighSurrogate(c)) {
                if (++i >= value.length() || !Character.isLowSurrogate(value.charAt(i))) return false;
            } else if (Character.isLowSurrogate(c)) return false;
        }
        return true;
    }
}
