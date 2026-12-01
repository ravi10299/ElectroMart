package com.electromart.suppliers;

import java.util.Locale;
import java.util.Set;
import org.springframework.util.MultiValueMap;
import tools.jackson.databind.JsonNode;
import com.electromart.auth.AuthFailure;
import com.electromart.suppliers.SupplierModels.*;

/** Strict supplier inputs. Optional strings are explicit JSON nulls, never guessed. */
public final class SupplierValidation {
    private SupplierValidation() { }

    public static Input input(JsonNode body) {
        if (body == null || !body.isObject()
                || !body.propertyNames().equals(Set.of("name", "phone", "gstin", "address"))) throw invalid();
        String name = text(required(body, "name"), 200);
        String phone = optional(body.get("phone"), 30);
        String gstin = optional(body.get("gstin"), 15);
        String address = optional(body.get("address"), 500);
        if (phone != null) {
            if (!phone.matches("[+0-9() .-]{6,30}")
                    || phone.replaceAll("[^0-9]", "").length() < 6) throw invalid();
        }
        if (gstin != null) {
            gstin = gstin.toUpperCase(Locale.ROOT);
            if (!gstin.matches("[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][0-9A-Z]Z[0-9A-Z]")) throw invalid();
        }
        return new Input(name, phone, gstin, address);
    }

    public static Query query(MultiValueMap<String,String> params) {
        if (!Set.of("page", "size", "search", "active").containsAll(params.keySet())
                || params.values().stream().anyMatch(v -> v == null || v.size() != 1)) throw invalid();
        int page = number(params.getFirst("page"), 0, 0, 10000);
        int size = number(params.getFirst("size"), 20, 1, 100);
        String search = params.getFirst("search");
        search = search == null ? "" : search.strip();
        if (search.codePointCount(0,search.length()) > 100 || !clean(search)) throw invalid();
        String active = params.getFirst("active");
        if (active != null && !Set.of("true","false").contains(active)) throw invalid();
        return new Query(page, size, search, active == null ? null : Boolean.valueOf(active));
    }

    public static void empty(JsonNode body) {
        if (body == null) return;
        if (!body.isObject() || !body.propertyNames().isEmpty()) throw invalid();
    }

    private static String required(JsonNode body, String key) {
        JsonNode field = body.get(key);
        if (field == null || !field.isString()) throw invalid();
        return field.asString();
    }
    private static String optional(JsonNode node, int max) {
        if (node == null) throw invalid();
        if (node.isNull()) return null;
        if (!node.isString()) throw invalid();
        String value = node.asString().strip();
        if (!clean(value) || value.codePointCount(0,value.length()) > max) throw invalid();
        return value.isEmpty() ? null : value;
    }
    private static String text(String input, int max) {
        String value = input.strip();
        if (value.isEmpty() || value.codePointCount(0,value.length()) > max || !clean(value)) throw invalid();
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
    private static int number(String value, int fallback, int min, int max) {
        if (value == null) return fallback;
        if (!value.matches("0|[1-9][0-9]{0,4}")) throw invalid();
        int n = Integer.parseInt(value);
        if (n < min || n > max) throw invalid();
        return n;
    }
    public static AuthFailure invalid() {
        return new AuthFailure(400, "INVALID_REQUEST", "Check the supplier name, contact and GSTIN fields.");
    }
}
