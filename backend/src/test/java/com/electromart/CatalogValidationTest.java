package com.electromart;

import java.util.Set;
import com.electromart.auth.AuthFailure;
import com.electromart.catalog.CatalogValidation;
import org.junit.jupiter.api.Test;
import org.springframework.util.LinkedMultiValueMap;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CatalogValidationTest {
    private final JsonMapper json = JsonMapper.builder().build();

    @Test void productUsesLosslessStringIdsAndRejectsMassAssignment() {
        String input = "{\"sku\":\" wire/a-1 \",\"name\":\" Cable \",\"categoryId\":\"9007199254740993\","
                + "\"baseUnitId\":\"2\",\"taxRateId\":\"3\",\"warrantyMonths\":12}";
        var product = CatalogValidation.product(json.readTree(input));
        assertThat(product.categoryId()).isEqualTo(9007199254740993L);
        assertThat(product.sku()).isEqualTo("WIRE/A-1");
        assertThat(product.name()).isEqualTo("Cable");
        assertThat(product.brandId()).isNull();
        assertThat(product.hsn()).isEmpty();
        for (String invalid : new String[]{input.replace("\"9007199254740993\"", "9007199254740993"),
                input.replace("\"9007199254740993\"", "\"01\""), input.replace("\"warrantyMonths\":12", "\"warrantyMonths\":12.5"),
                input.replace("\"warrantyMonths\":12", "\"warrantyMonths\":\"12\""),
                input.replace("\"warrantyMonths\":12", "\"warrantyMonths\":1201"),
                input.replace("\"sku\":\" wire/a-1 \"", "\"sku\":\"K-1\""),
                input.replace("\"name\":\" Cable \"", "\"name\":\"Cable\",\"active\":true"),
                input.replace("\"name\":\" Cable \"", "\"name\":\"Cable\",\"purchaseCost\":\"1\"")}) {
            assertThatThrownBy(() -> CatalogValidation.product(json.readTree(invalid))).isInstanceOf(AuthFailure.class);
        }
    }

    @Test void taxRatesPreserveDecimalPrecisionAndRejectInvalidDatesOrCoercion() {
        var tax = CatalogValidation.tax(json.readTree("{\"code\":\" test \",\"rate\":\"12.3456\",\"effectiveFrom\":\"2026-11-30\"}"));
        assertThat(tax.rate().toPlainString()).isEqualTo("12.3456");
        assertThat(tax.code()).isEqualTo("TEST");
        for (String value : new String[]{"-1", "100.0001", "1e1", "00", "1.00001", "+1"}) {
            assertThatThrownBy(() -> CatalogValidation.tax(json.readTree("{\"code\":\"TEST\",\"rate\":\"" + value
                    + "\",\"effectiveFrom\":\"2026-11-30\"}"))).isInstanceOf(AuthFailure.class);
        }
        assertThatThrownBy(() -> CatalogValidation.tax(json.readTree("{\"code\":\"TEST\",\"rate\":12,\"effectiveFrom\":\"2026-11-30\"}")))
                .isInstanceOf(AuthFailure.class);
        assertThatThrownBy(() -> CatalogValidation.tax(json.readTree("{\"code\":\"TEST\",\"rate\":\"0\",\"effectiveFrom\":\"2026-02-29\"}")))
                .isInstanceOf(AuthFailure.class);
        assertThatThrownBy(() -> CatalogValidation.tax(json.readTree("{\"code\":\"TEST\",\"rate\":\"0\",\"effectiveFrom\":\"2026-11-30\",\"effectiveTo\":\"2026-11-29\"}")))
                .isInstanceOf(AuthFailure.class);
    }

    @Test void versionsRequireOneStrongCanonicalEtag() {
        assertThat(CatalogValidation.version("\"0\"")).isZero();
        assertThat(CatalogValidation.version("\"9007199254740993\"")).isEqualTo(9007199254740993L);
        assertThatThrownBy(() -> CatalogValidation.version(null)).isInstanceOfSatisfying(AuthFailure.class,
                failure -> assertThat(failure.status()).isEqualTo(428));
        for (String invalid : new String[]{"0", "W/\"0\"", "*", "\"0\",\"1\"", "\"01\"", "\"-1\"", "\"9223372036854775808\""}) {
            assertThatThrownBy(() -> CatalogValidation.version(invalid)).isInstanceOf(AuthFailure.class);
        }
    }

    @Test void boundedQueryRejectsUnknownDuplicateAndInjectionSorts() {
        var parameters = new LinkedMultiValueMap<String, String>();
        var defaults = CatalogValidation.query(parameters, Set.of("id", "name"));
        assertThat(defaults.page()).isZero(); assertThat(defaults.size()).isEqualTo(20);
        assertThat(defaults.sort()).isEqualTo("id"); assertThat(defaults.ascending()).isFalse();
        parameters.add("sort", "name,asc"); parameters.add("search", "a%_!");
        assertThat(CatalogValidation.query(parameters, Set.of("id", "name")).search()).isEqualTo("a%_!");
        assertThat(CatalogValidation.like("a%_!")).isEqualTo("%a!%!_!!%");
        parameters.add("sort", "id,desc");
        assertThatThrownBy(() -> CatalogValidation.query(parameters, Set.of("id", "name"))).isInstanceOf(AuthFailure.class);
        parameters.clear(); parameters.add("sort", "id;DROP TABLE users,asc");
        assertThatThrownBy(() -> CatalogValidation.query(parameters, Set.of("id", "name"))).isInstanceOf(AuthFailure.class);
        parameters.clear(); parameters.add("shopId", "1");
        assertThatThrownBy(() -> CatalogValidation.query(parameters, Set.of("id", "name"))).isInstanceOf(AuthFailure.class);
        parameters.clear(); parameters.add("size", "101");
        assertThatThrownBy(() -> CatalogValidation.query(parameters, Set.of("id", "name"))).isInstanceOf(AuthFailure.class);
    }

    @Test void masterNamesAndRequiredBooleanAreStrict() {
        assertThat(CatalogValidation.name(json.readTree("{\"name\":\" तार और केबल \"}")).name()).isEqualTo("तार और केबल");
        assertThatThrownBy(() -> CatalogValidation.name(json.readTree("{\"name\":\"   \"}"))).isInstanceOf(AuthFailure.class);
        assertThatThrownBy(() -> CatalogValidation.name(json.readTree("{\"name\":\"x\\u0000\"}"))).isInstanceOf(AuthFailure.class);
        assertThatThrownBy(() -> CatalogValidation.unit(json.readTree("{\"code\":\"MTR\",\"name\":\"Metre\",\"fractional\":\"true\"}")))
                .isInstanceOf(AuthFailure.class);
        assertThatThrownBy(() -> CatalogValidation.unit(json.readTree("{\"code\":\"MTR\",\"name\":\"Metre\"}")))
                .isInstanceOf(AuthFailure.class);
    }

    @Test void deactivateAcceptsOnlyAnAbsentBodyOrEmptyObject() {
        CatalogValidation.empty(null);
        CatalogValidation.empty(json.readTree("{}"));
        for (String invalid : new String[]{"null", "[]", "true", "{\"active\":false}"}) {
            assertThatThrownBy(() -> CatalogValidation.empty(json.readTree(invalid))).isInstanceOf(AuthFailure.class);
        }
    }
}
