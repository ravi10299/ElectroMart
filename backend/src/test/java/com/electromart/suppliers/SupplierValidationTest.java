package com.electromart.suppliers;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.util.LinkedMultiValueMap;
import tools.jackson.databind.json.JsonMapper;
import com.electromart.auth.AuthFailure;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SupplierValidationTest {
    private final JsonMapper json=new JsonMapper();
    @Test void acceptsTrimmedNullableFieldsAndCanonicalGstin() throws Exception {
        var supplier=SupplierValidation.input(json.readTree(
            "{\"name\":\"  Shree Electricals  \",\"phone\":\"+91 90000 00000\","
            +"\"gstin\":\"09abcde1234f1z2\",\"address\":\"  Varanasi  \"}"));
        assertThat(supplier.name()).isEqualTo("Shree Electricals");
        assertThat(supplier.phone()).isEqualTo("+91 90000 00000");
        assertThat(supplier.gstin()).isEqualTo("09ABCDE1234F1Z2");
        assertThat(supplier.address()).isEqualTo("Varanasi");
        var blank=SupplierValidation.input(json.readTree(
            "{\"name\":\"New Supplier\",\"phone\":null,\"gstin\":null,\"address\":\"  \"}"));
        assertThat(blank.address()).isNull();
        assertThat(blank.gstin()).isNull();
    }
    @Test void blocksCoercionUnknownFieldsBadGstinPhoneAndControlText() throws Exception {
        for(String payload:new String[] {
            "{\"name\":10,\"phone\":null,\"gstin\":null,\"address\":null}",
            "{\"name\":\"  \",\"phone\":null,\"gstin\":null,\"address\":null}",
            "{\"name\":\"ABC\",\"phone\":\"call me\",\"gstin\":null,\"address\":null}",
            "{\"name\":\"ABC\",\"phone\":null,\"gstin\":\"BAD\",\"address\":null}",
            "{\"name\":\"ABC\",\"phone\":null,\"gstin\":null,\"address\":null,\"shopId\":\"3\"}",
            "{\"name\":\"ABC\",\"phone\":null,\"gstin\":null}",
            "{\"name\":\"ABC\\nDef\",\"phone\":null,\"gstin\":null,\"address\":null}"
        }) {
            assertThatThrownBy(()->SupplierValidation.input(json.readTree(payload)))
                .isInstanceOf(AuthFailure.class);
        }
    }
    @Test void rejectsUnrecognizedQueriesAndDuplicateParams() {
        var query=new LinkedMultiValueMap<String,String>();
        query.add("page","0");query.add("size","20");query.add("active","true");
        query.add("search","Shree");
        assertThat(SupplierValidation.query(query).search()).isEqualTo("Shree");
        query.add("page","1");
        assertThatThrownBy(()->SupplierValidation.query(query)).isInstanceOf(AuthFailure.class);
        query.remove("page");query.add("oops","anything");
        assertThatThrownBy(()->SupplierValidation.query(query)).isInstanceOf(AuthFailure.class);
    }
}
