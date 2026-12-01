package com.electromart.storefront;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import com.electromart.auth.AuthPrincipal;
import com.electromart.auth.web.AuthHttp;
import com.electromart.catalog.CatalogValidation;
import com.electromart.storefront.StorefrontModels.*;

@RestController
@RequestMapping("/api/v1/storefront")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class StorefrontController {
    private final StorefrontService service;
    private final AuthHttp http;
    public StorefrontController(StorefrontService service, AuthHttp http) {
        this.service = service; this.http = http;
    }

    @GetMapping("/categories")
    public AuthHttp.SuccessResponse<java.util.List<Category>> categories() {
        return http.success(service.categories(), "Public product categories.");
    }

    @GetMapping("/products")
    public AuthHttp.SuccessResponse<Page<Product>> products(@RequestParam MultiValueMap<String, String> parameters) {
        return http.success(service.products(StorefrontValidation.query(parameters)), "Published products.");
    }

    @GetMapping("/products/{slug}")
    public AuthHttp.SuccessResponse<Product> product(@PathVariable String slug) {
        return http.success(service.product(StorefrontValidation.slug(slug)), "Published product.");
    }

    @GetMapping("/manage/listings/{id}")
    public ResponseEntity<AuthHttp.SuccessResponse<ManagementListing>> management(
            @AuthenticationPrincipal AuthPrincipal principal, @PathVariable String id) {
        return entity(service.management(principal, CatalogValidation.positiveId(id)), "Listing details.");
    }

    @PostMapping("/manage/listings")
    public ResponseEntity<AuthHttp.SuccessResponse<ManagementListing>> create(
            @AuthenticationPrincipal AuthPrincipal principal, @RequestBody JsonNode body,
            HttpServletRequest request) {
        return entity(service.create(principal, StorefrontValidation.listing(body, true),
                http.correlation(request)), "Unpublished listing created.");
    }

    @PutMapping("/manage/listings/{id}")
    public ResponseEntity<AuthHttp.SuccessResponse<ManagementListing>> update(
            @AuthenticationPrincipal AuthPrincipal principal, @PathVariable String id,
            @RequestHeader(value = "If-Match", required = false) String match,
            @RequestBody JsonNode body, HttpServletRequest request) {
        return entity(service.update(principal, CatalogValidation.positiveId(id),
                CatalogValidation.version(match), StorefrontValidation.listing(body, false),
                http.correlation(request)), "Listing updated.");
    }

    private ResponseEntity<AuthHttp.SuccessResponse<ManagementListing>> entity(
            ManagementListing value, String message) {
        return ResponseEntity.ok().eTag("\"" + value.version() + "\"")
                .body(http.success(value, message));
    }
}
