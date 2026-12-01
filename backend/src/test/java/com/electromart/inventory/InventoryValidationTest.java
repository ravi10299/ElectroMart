package com.electromart.inventory;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import com.electromart.auth.AuthFailure;

class InventoryValidationTest {
    private final JsonMapper json=new JsonMapper();

    @Test void exactPhysicalCountInputs() throws Exception {
        var valid=InventoryValidation.count(json.readTree(
            "{\"productId\":\"123\",\"countedQuantity\":\"12.345678\",\"reason\":\"Opening stock\"}"));
        assertThat(valid.productId()).isEqualTo(123);
        assertThat(valid.countedQuantity().toPlainString()).isEqualTo("12.345678");
        for(String invalid:new String[]{
            "{\"productId\":123,\"countedQuantity\":\"1\",\"reason\":\"Count\"}",
            "{\"productId\":\"1\",\"countedQuantity\":1,\"reason\":\"Count\"}",
            "{\"productId\":\"1\",\"countedQuantity\":\"-1\",\"reason\":\"Count\"}",
            "{\"productId\":\"1\",\"countedQuantity\":\"01\",\"reason\":\"Count\"}",
            "{\"productId\":\"1\",\"countedQuantity\":\"1.1234567\",\"reason\":\"Count\"}",
            "{\"productId\":\"1\",\"countedQuantity\":\"1\",\"reason\":\" \"}",
            "{\"productId\":\"1\",\"countedQuantity\":\"1\",\"reason\":\"Count\",\"shopId\":\"2\"}"
        }) {
            assertThatThrownBy(()->InventoryValidation.count(json.readTree(invalid)))
                .isInstanceOf(AuthFailure.class);
        }
    }
    @Test void requestKeyMustBeGuid() {
        assertThat(InventoryValidation.key("A147B1D7-14BA-44AE-9B2E-29DF5D11D5B4"))
            .isEqualTo("a147b1d7-14ba-44ae-9b2e-29df5d11d5b4");
        assertThatThrownBy(()->InventoryValidation.key("retry-123")).isInstanceOf(AuthFailure.class);
    }
}
