package com.electromart;

import java.util.LinkedHashMap;
import java.util.Map;
import com.electromart.auth.AuthFailure;
import com.electromart.catalog.trade.TradeModels;
import com.electromart.catalog.trade.TradeValidation;
import org.junit.jupiter.api.Test;
import org.springframework.util.LinkedMultiValueMap;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TradeValidationTest {
    private final JsonMapper json = JsonMapper.builder().build();

    @Test void pricesKeepExactFourPlaceDecimalsAndIndependentOptionalWholesale() {
        var input = TradeValidation.price(json.valueToTree(price("999999999999999.9999", null)));
        assertThat(input.retailPrice().toPlainString()).isEqualTo("999999999999999.9999");
        assertThat(input.wholesalePrice()).isNull();
        assertThat(input.reason()).isEqualTo("Reviewed amount");
        assertThat(input.taxBasis()).isEqualTo(TradeModels.TaxBasis.EXCLUSIVE);
        var tiers = TradeValidation.price(json.valueToTree(price("0", "1.2")));
        assertThat(tiers.retailPrice().toPlainString()).isEqualTo("0.0000");
        assertThat(tiers.wholesalePrice().toPlainString()).isEqualTo("1.2000");
    }

    @Test void pricesRejectCoercionOverflowRoundingAndMassAssignment() {
        for (Object amount : new Object[]{1, 1.5, true, "-1", "+1", "00", "01.2", "1e3", "1.", ".1",
                "1.00001", "1000000000000000", " 1", "1 ", "NaN", ""}) {
            assertThatThrownBy(() -> TradeValidation.price(json.valueToTree(price(amount, null)))).isInstanceOf(AuthFailure.class);
            assertThatThrownBy(() -> TradeValidation.price(json.valueToTree(price("1", amount)))).isInstanceOf(AuthFailure.class);
        }
        for (String missing : new String[]{"retailPrice", "wholesalePrice", "taxBasis", "reason"}) {
            var body = price("1", null); body.remove(missing);
            assertThatThrownBy(() -> TradeValidation.price(json.valueToTree(body))).isInstanceOf(AuthFailure.class);
        }
        for (String foreign : new String[]{"shopId", "productUnitId", "createdBy", "currency", "version", "purchaseCost"}) {
            var body = price("1", null); body.put(foreign, "1");
            assertThatThrownBy(() -> TradeValidation.price(json.valueToTree(body))).isInstanceOf(AuthFailure.class);
        }
        for (Object basis : new Object[]{"inclusive", "INCLUSIVE ", "NONE", 1, false}) {
            var body = price("1", null); body.put("taxBasis", basis);
            assertThatThrownBy(() -> TradeValidation.price(json.valueToTree(body))).isInstanceOf(AuthFailure.class);
        }
    }

    @Test void barcodeModesAreExplicitAndPreserveLeadingZerosAndCase() {
        var barcode = TradeValidation.barcode(json.readTree("{\"mode\":\"MANUAL\",\"barcode\":\"001Ab/c-9._\"}"));
        assertThat(barcode.barcode()).isEqualTo("001Ab/c-9._");
        assertThat(TradeValidation.barcode(json.readTree("{\"mode\":\"GENERATE\",\"barcode\":null}")).barcode()).isNull();
        for (String value : new String[]{" 001", "001 ", "/001", "é123", "1\n2", "1:2", "1\\2", "", "A".repeat(101)}) {
            assertThatThrownBy(() -> TradeValidation.barcode(json.valueToTree(Map.of("mode", "MANUAL", "barcode", value))))
                    .isInstanceOf(AuthFailure.class);
        }
        for (String body : new String[]{"{\"mode\":\"MANUAL\",\"barcode\":null}", "{\"mode\":\"GENERATE\",\"barcode\":\"A\"}",
                "{\"mode\":\"GENERATE\"}", "{\"barcode\":\"A\"}", "{\"mode\":\"MANUAL\",\"barcode\":123}",
                "{\"mode\":\"manual\",\"barcode\":\"A\"}", "{\"mode\":\"MANUAL\",\"barcode\":\"A\",\"productUnitId\":\"1\"}"}) {
            assertThatThrownBy(() -> TradeValidation.barcode(json.readTree(body))).isInstanceOf(AuthFailure.class);
        }
    }

    @Test void reasonsAreBoundedUnicodeAndRejectControlsAndMalformedSurrogates() {
        assertThat(TradeValidation.deactivate(json.valueToTree(Map.of("reason", "  नया पहचान कोड  "))).reason()).isEqualTo("नया पहचान कोड");
        assertThat(TradeValidation.deactivate(json.valueToTree(Map.of("reason", "😀".repeat(255)))).reason().codePointCount(0, 510)).isEqualTo(255);
        for (String reason : new String[]{"", "   ", "A".repeat(256), "😀".repeat(256), "a\u0000b", "a\nb", "a\tb", "a\uD800b", "a\uDC00b"}) {
            assertThatThrownBy(() -> TradeValidation.deactivate(json.valueToTree(Map.of("reason", reason)))).isInstanceOf(AuthFailure.class);
        }
        for (String body : new String[]{"null", "[]", "{}", "{\"reason\":null}", "{\"reason\":1}", "{\"reason\":\"x\",\"active\":false}"}) {
            assertThatThrownBy(() -> TradeValidation.deactivate(json.readTree(body))).isInstanceOf(AuthFailure.class);
        }
    }

    @Test void pagesRejectUnknownDuplicateAndUnboundedParameters() {
        var values = new LinkedMultiValueMap<String, String>();
        var defaults = TradeValidation.query(values, true);
        assertThat(defaults.page()).isZero(); assertThat(defaults.size()).isEqualTo(20); assertThat(defaults.active()).isNull();
        values.add("page", "10000"); values.add("size", "100"); values.add("active", "false");
        assertThat(TradeValidation.query(values, true).active()).isFalse();
        assertThatThrownBy(() -> TradeValidation.query(values, false)).isInstanceOf(AuthFailure.class);
        for (Map.Entry<String, String> entry : Map.of("page", "10001", "size", "101", "active", "TRUE", "shopId", "1", "sort", "id,desc").entrySet()) {
            values.clear(); values.add(entry.getKey(), entry.getValue());
            assertThatThrownBy(() -> TradeValidation.query(values, true)).isInstanceOf(AuthFailure.class);
        }
        values.clear(); values.add("page", "0"); values.add("page", "1");
        assertThatThrownBy(() -> TradeValidation.query(values, true)).isInstanceOf(AuthFailure.class);
        values.clear(); values.add("page", "01");
        assertThatThrownBy(() -> TradeValidation.query(values, true)).isInstanceOf(AuthFailure.class);
        values.clear(); values.add("size", "0");
        assertThatThrownBy(() -> TradeValidation.query(values, true)).isInstanceOf(AuthFailure.class);
    }

    @Test void lookupRequiresExactlyOneExactBarcodeAndDetailHasNoQueryParameters() {
        var values = new LinkedMultiValueMap<String, String>();
        assertThatThrownBy(() -> TradeValidation.lookup(values)).isInstanceOf(AuthFailure.class);
        values.add("barcode", "001Ab/2");
        assertThat(TradeValidation.lookup(values)).isEqualTo("001Ab/2");
        assertThatThrownBy(() -> TradeValidation.noQuery(values)).isInstanceOf(AuthFailure.class);
        values.add("barcode", "001Ab/2");
        assertThatThrownBy(() -> TradeValidation.lookup(values)).isInstanceOf(AuthFailure.class);
        values.clear(); values.add("barcode", "001"); values.add("shopId", "1");
        assertThatThrownBy(() -> TradeValidation.lookup(values)).isInstanceOf(AuthFailure.class);
    }

    private static Map<String, Object> price(Object retail, Object wholesale) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("retailPrice", retail); body.put("wholesalePrice", wholesale);
        body.put("taxBasis", "EXCLUSIVE"); body.put("reason", " Reviewed amount ");
        return body;
    }
}
