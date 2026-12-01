package com.electromart.storefront;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.util.LinkedMultiValueMap;
import com.electromart.auth.AuthFailure;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StorefrontValidationTest {
    private final JsonMapper json = JsonMapper.builder().build();

    @Test void acceptsSafeImagesAndRejectsExternalAndTraversalPaths() {
        var listing = json.valueToTree(Map.of(
                "productId", "42", "slug", "phone-42", "shortDescription", "Phone",
                "description", "A reliable device", "featured", false,
                "images", java.util.List.of(Map.of(
                        "assetPath", "/product-images/phone-42/front.webp", "altText", "Front view"))));
        var parsed = StorefrontValidation.listing(listing, true);
        assertThat(parsed.productId()).isEqualTo(42L);
        assertThat(parsed.images()).hasSize(1);
        assertThat(parsed.published()).isFalse();

        for (String unsafe : java.util.List.of("https://other.invalid/image.png",
                "/product-images/../private.jpg", "/product-images/phone/x.svg",
                "//other.invalid/x.jpg", "/product-images/x/onerror.jpg?x=1")) {
            var malicious = json.valueToTree(Map.of("productId", "42",
                    "slug", "phone-42", "shortDescription", "", "description", "",
                    "featured", false, "images", java.util.List.of(
                            Map.of("assetPath", unsafe, "altText", "Front"))));
            assertThatThrownBy(() -> StorefrontValidation.listing(malicious, true))
                    .isInstanceOf(AuthFailure.class);
        }
    }

    @Test void publishRequiresImagesAndRejectsUnknownFields() {
        var empty = json.valueToTree(Map.of("slug", "phone-42", "shortDescription", "",
                "description", "", "featured", false, "published", true, "images", java.util.List.of()));
        assertThatThrownBy(() -> StorefrontValidation.listing(empty, false))
                .isInstanceOf(AuthFailure.class);
        var elevation = json.valueToTree(Map.of("productId", "42", "slug", "phone-42",
                "shortDescription", "", "description", "", "featured", false,
                "images", java.util.List.of(), "shopId", "1"));
        assertThatThrownBy(() -> StorefrontValidation.listing(elevation, true))
                .isInstanceOf(AuthFailure.class);
    }

    @Test void boundsPublicQueriesAndRejectsUnknownParameters() {
        var query = new LinkedMultiValueMap<String, String>();
        query.add("q", "Mobile");
        query.add("page", "3");
        query.add("size", "30");
        assertThat(StorefrontValidation.query(query).page()).isEqualTo(3);
        query.add("size", "40");
        assertThatThrownBy(() -> StorefrontValidation.query(query)).isInstanceOf(AuthFailure.class);
        query.remove("size");
        query.add("sort", "1;DROP TABLE products");
        assertThatThrownBy(() -> StorefrontValidation.query(query)).isInstanceOf(AuthFailure.class);
    }
}
