package com.electromart.inventory;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Set;
import org.springframework.util.MultiValueMap;
import tools.jackson.databind.JsonNode;
import com.electromart.auth.AuthFailure;
import com.electromart.catalog.CatalogValidation;
import com.electromart.inventory.InventoryModels.*;

/** Quantity and IDs are exact decimal strings; rejects unknown fields and coercion. */
public final class InventoryValidation {
    private InventoryValidation() { }
    public static CountInput count(JsonNode body) {
        if (body == null || !body.isObject() || !body.propertyNames().equals(Set.of("productId","countedQuantity","reason"))) {
            throw invalid();
        }
        return new CountInput(CatalogValidation.positiveId(string(body.get("productId"))),
                quantity(string(body.get("countedQuantity"))), reason(string(body.get("reason"))));
    }
    public static BigDecimal quantity(String value) {
        if (value == null || !value.matches("(0|[1-9][0-9]{0,12})(\\.[0-9]{1,6})?")) throw invalid();
        return new BigDecimal(value).setScale(6);
    }
    public static Query balanceQuery(MultiValueMap<String,String> params) {
        checkQuery(params, Set.of("page", "size", "search"));
        String search = params.getFirst("search");
        search = search == null ? "" : search.strip();
        if (search.codePointCount(0,search.length()) > 100 || !clean(search)) throw invalid();
        return new Query(integer(params.getFirst("page"),0,0,10000),
                integer(params.getFirst("size"),20,1,100),search);
    }
    public static Query movementQuery(MultiValueMap<String,String> params) {
        checkQuery(params, Set.of("page","size","productId"));
        CatalogValidation.positiveId(params.getFirst("productId"));
        return new Query(integer(params.getFirst("page"),0,0,10000),
                integer(params.getFirst("size"),20,1,100),"");
    }
    public static void noQuery(MultiValueMap<String,String> params) {
        if (!params.isEmpty()) throw invalid();
    }
    public static String key(String value) {
        if (value == null || !value.matches("[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")) throw invalid();
        return value.toLowerCase(Locale.ROOT);
    }
    private static void checkQuery(MultiValueMap<String,String> params, Set<String> allowed) {
        if (!allowed.containsAll(params.keySet()) || params.values().stream().anyMatch(v -> v == null || v.size()!=1)) throw invalid();
    }
    private static String string(JsonNode node) {
        if (node == null || !node.isString()) throw invalid();
        return node.asString();
    }
    private static String reason(String input) {
        String value=input.strip();
        if (value.isEmpty() || value.codePointCount(0,value.length())>255 || !clean(value)) throw invalid();
        return value;
    }
    private static boolean clean(String value) {
        for (int i=0;i<value.length();i++) {
            char c=value.charAt(i);
            if (Character.isISOControl(c)) return false;
            if (Character.isHighSurrogate(c)) {
                if (++i>=value.length() || !Character.isLowSurrogate(value.charAt(i))) return false;
            } else if (Character.isLowSurrogate(c)) return false;
        }
        return true;
    }
    private static int integer(String raw, int fallback, int min, int max) {
        if (raw==null) return fallback;
        if (!raw.matches("0|[1-9][0-9]{0,4}")) throw invalid();
        int n=Integer.parseInt(raw);
        if (n<min || n>max) throw invalid();
        return n;
    }
    public static AuthFailure invalid() {
        return new AuthFailure(400,"INVALID_REQUEST","Check the stock count, quantity and request fields.");
    }
}
