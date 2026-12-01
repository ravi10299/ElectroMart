package com.electromart.purchase;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import com.electromart.auth.AuthFailure;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PurchaseValidationTest {
    private final JsonMapper json=new JsonMapper();
    private static String body(String item) {
        return "{\"supplierId\":\"1\",\"documentReference\":\" INV-100 \",\"documentDate\":\"2026-12-01\","
                + "\"items\":[" + item + "]}";
    }
    private static String item(String quantity,String cost) {
        return "{\"productId\":\"3\",\"quantity\":\"" + quantity + "\",\"unitCost\":\"" + cost + "\"}";
    }
    @Test void receiptHasExactIdsCostsAndQuantities() throws Exception {
        var input=PurchaseValidation.receipt(json.readTree(body(item("1.123456","10.4321"))));
        assertThat(input.documentReference()).isEqualTo("INV-100");
        assertThat(input.items()).hasSize(1);
        assertThat(input.items().getFirst().quantity().toPlainString()).isEqualTo("1.123456");
        assertThat(input.items().getFirst().unitCost().toPlainString()).isEqualTo("10.4321");
        assertThat(PurchaseValidation.receipt(json.readTree(body(item("1","0"))))
                .items().getFirst().unitCost().toPlainString()).isEqualTo("0.0000");
    }
    @Test void invalidAndDuplicateGoodsReceiptLinesFail() throws Exception {
        for(String invalid:new String[]{
            body(item("0","2")),body(item("-1","2")),body(item("1.0000001","2")),
            body(item("1","-1")),body(item("1","1e2")),
            body(item("1000000000","2")),
            body(item("1","10000000000")),
            body(item("1","1")+","+item("2","1")),
            body("{\"productId\":3,\"quantity\":\"1\",\"unitCost\":\"2\"}"),
            "{\"supplierId\":\"1\",\"documentReference\":\"\",\"documentDate\":\"2026-12-01\",\"items\":[]}"
        }) {
            assertThatThrownBy(()->PurchaseValidation.receipt(json.readTree(invalid)))
                    .isInstanceOf(AuthFailure.class);
        }
    }
}
