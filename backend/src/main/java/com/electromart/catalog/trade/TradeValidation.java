package com.electromart.catalog.trade;

import java.math.BigDecimal;
import java.util.Set;
import org.springframework.util.MultiValueMap;
import tools.jackson.databind.JsonNode;
import com.electromart.auth.AuthFailure;
import com.electromart.catalog.trade.TradeModels.*;

/** Strict wire parsing: no floating point conversion, trimming identifiers, or accepting ownership fields. */
public final class TradeValidation {
    private TradeValidation() { }

    public static PriceInput price(JsonNode body) {
        object(body, Set.of("retailPrice", "wholesalePrice", "taxBasis", "reason"));
        BigDecimal retail = amount(required(body, "retailPrice"));
        JsonNode wholesale = required(body, "wholesalePrice");
        TaxBasis basis;
        try { basis = TaxBasis.valueOf(string(required(body, "taxBasis"))); }
        catch (IllegalArgumentException failure) { throw invalid(); }
        return new PriceInput(retail, wholesale.isNull() ? null : amount(wholesale), basis,
                reason(required(body, "reason")));
    }

    public static BarcodeInput barcode(JsonNode body) {
        object(body, Set.of("mode", "barcode"));
        BarcodeMode mode;
        try { mode = BarcodeMode.valueOf(string(required(body, "mode"))); }
        catch (IllegalArgumentException failure) { throw invalid(); }
        JsonNode value = required(body, "barcode");
        if (mode == BarcodeMode.GENERATE) {
            if (!value.isNull()) throw invalid();
            return new BarcodeInput(mode, null);
        }
        return new BarcodeInput(mode, barcodeValue(string(value)));
    }

    public static DeactivateInput deactivate(JsonNode body) {
        object(body, Set.of("reason"));
        return new DeactivateInput(reason(required(body, "reason")));
    }

    public static Query query(MultiValueMap<String, String> parameters, boolean barcodes) {
        Set<String> allowed = barcodes ? Set.of("page", "size", "active") : Set.of("page", "size");
        parameters.forEach((key, values) -> {
            if (!allowed.contains(key) || values == null || values.size() != 1 || values.getFirst() == null) throw invalid();
        });
        int page = number(parameters.getFirst("page"), 0, 0, 10000);
        int size = number(parameters.getFirst("size"), 20, 1, 100);
        String active = parameters.getFirst("active");
        if (active != null && !Set.of("true", "false").contains(active)) throw invalid();
        return new Query(page, size, active == null ? null : Boolean.valueOf(active));
    }

    public static String lookup(MultiValueMap<String, String> parameters) {
        if (parameters.size() != 1 || !parameters.containsKey("barcode")
                || parameters.get("barcode") == null || parameters.get("barcode").size() != 1) throw invalid();
        return barcodeValue(parameters.getFirst("barcode"));
    }

    public static void noQuery(MultiValueMap<String, String> parameters) {
        if (!parameters.isEmpty()) throw invalid();
    }

    public static AuthFailure invalid() {
        return new AuthFailure(400, "INVALID_REQUEST", "Check the selling configuration fields and request parameters.");
    }

    private static BigDecimal amount(JsonNode node) {
        String value = string(node);
        if (!value.matches("(0|[1-9][0-9]{0,14})(\\.[0-9]{1,4})?")) throw invalid();
        return new BigDecimal(value).setScale(4);
    }
    private static String barcodeValue(String value) {
        if (value == null || !value.matches("[A-Za-z0-9][A-Za-z0-9._/-]{0,99}")) throw invalid();
        return value;
    }
    private static String reason(JsonNode node) {
        String value = string(node);
        for (int i = 0; i < value.length(); i++) {
            char current = value.charAt(i);
            if (Character.isISOControl(current)) throw invalid();
            if (Character.isHighSurrogate(current)) {
                if (i + 1 >= value.length() || !Character.isLowSurrogate(value.charAt(++i))) throw invalid();
            } else if (Character.isLowSurrogate(current)) throw invalid();
        }
        value = value.strip();
        if (value.isEmpty() || value.codePointCount(0, value.length()) > 255) throw invalid();
        return value;
    }
    private static void object(JsonNode body, Set<String> allowed) {
        if (body == null || !body.isObject()) throw invalid();
        for (String field : body.propertyNames()) if (!allowed.contains(field)) throw invalid();
    }
    private static JsonNode required(JsonNode body, String field) {
        JsonNode value = body.get(field);
        if (value == null) throw invalid();
        return value;
    }
    private static String string(JsonNode node) {
        if (node == null || !node.isString()) throw invalid();
        return node.asString();
    }
    private static int number(String value, int fallback, int min, int max) {
        if (value == null) return fallback;
        if (!value.matches("0|[1-9][0-9]{0,4}")) throw invalid();
        int number = Integer.parseInt(value);
        if (number < min || number > max) throw invalid();
        return number;
    }
}
