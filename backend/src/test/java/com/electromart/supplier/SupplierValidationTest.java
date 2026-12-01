package com.electromart.supplier;

import org.junit.jupiter.api.Test;
import org.springframework.util.LinkedMultiValueMap;
import tools.jackson.databind.json.JsonMapper;
import com.electromart.auth.AuthFailure;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SupplierValidationTest {
    private final JsonMapper json=new JsonMapper();

    @Test void supplierFieldsAreStrictAndOptional() throws Exception {
        var input=SupplierValidation.input(json.readTree(
                "{\"name\":\"  Light Supply  \",\"gstin\":\"27aaaaa0000a1z5\","
                + "\"phone\":\"+91 99999 88888\",\"address\":\"  Market road  \"}"));
        assertThat(input.name()).isEqualTo("Light Supply");
        assertThat(input.gstin()).isEqualTo("27AAAAA0000A1Z5");
        assertThat(input.address()).isEqualTo("Market road");
        assertThat(SupplierValidation.input(json.readTree("{\"name\":\"Only name\"}")).gstin()).isNull();
        for(String invalid:new String[]{
            "{\"name\":\"\"}",
            "{\"name\":123}",
            "{\"name\":\"Supplier\",\"extra\":\"secret\"}",
            "{\"name\":\"Supplier\",\"gstin\":\"INVALID\"}",
            "{\"name\":\"Supplier\",\"phone\":\"not a phone\"}",
            "{\"name\":\"Supplier\\nSecond\"}"
        }) {
            assertThatThrownBy(()->SupplierValidation.input(json.readTree(invalid)))
                    .isInstanceOf(AuthFailure.class);
        }
    }
    @Test void supplierListBoundsAndFilter() {
        var params=new LinkedMultiValueMap<String,String>();
        params.add("active","true"); params.add("size","100");
        assertThat(SupplierValidation.query(params).size()).isEqualTo(100);
        params.set("size","101");
        assertThatThrownBy(()->SupplierValidation.query(params)).isInstanceOf(AuthFailure.class);
    }
}
