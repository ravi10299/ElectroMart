package com.electromart.catalog;

import java.util.Set;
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
import com.electromart.auth.web.AuthBoundaryFilter;
import com.electromart.auth.web.AuthHttp;
import com.electromart.catalog.CatalogModels.*;

@RestController
@RequestMapping("/api/v1")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class CatalogController {
    private final CatalogService service;
    private final AuthHttp http;
    public CatalogController(CatalogService service, AuthHttp http) { this.service = service; this.http = http; }

    @GetMapping({"/categories", "/brands", "/units", "/tax-rates"})
    public AuthHttp.SuccessResponse<Page<Versioned>> listMasters(@AuthenticationPrincipal AuthPrincipal actor,
            @RequestParam MultiValueMap<String, String> parameters, HttpServletRequest request) {
        Kind kind = kind(request);
        return http.success(service.listMasters(actor, kind, CatalogValidation.query(parameters, kind.sorts)), "Catalogue records.");
    }
    @GetMapping({"/categories/{id}", "/brands/{id}", "/units/{id}", "/tax-rates/{id}"})
    public ResponseEntity<AuthHttp.SuccessResponse<Versioned>> master(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable("id") String id, HttpServletRequest request) {
        return entity(service.getMaster(actor, kind(request), CatalogValidation.positiveId(id)), "Catalogue record.");
    }
    @PostMapping({"/categories", "/brands"})
    public ResponseEntity<AuthHttp.SuccessResponse<Versioned>> createName(@AuthenticationPrincipal AuthPrincipal actor,
            @RequestBody JsonNode body, HttpServletRequest request) {
        return entity(service.createName(actor, kind(request), CatalogValidation.name(body), http.correlation(request)), "Catalogue record created.");
    }
    @PutMapping({"/categories/{id}", "/brands/{id}"})
    public ResponseEntity<AuthHttp.SuccessResponse<Versioned>> updateName(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable("id") String id, @RequestHeader(value = "If-Match", required = false) String match,
            @RequestBody JsonNode body, HttpServletRequest request) {
        return entity(service.updateName(actor, kind(request), CatalogValidation.positiveId(id), CatalogValidation.version(match),
                CatalogValidation.name(body), http.correlation(request)), "Catalogue record updated.");
    }
    @PostMapping("/units")
    public ResponseEntity<AuthHttp.SuccessResponse<Versioned>> createUnit(@AuthenticationPrincipal AuthPrincipal actor,
            @RequestBody JsonNode body, HttpServletRequest request) {
        return entity(service.createUnit(actor, CatalogValidation.unit(body), http.correlation(request)), "Unit created.");
    }
    @PutMapping("/units/{id}")
    public ResponseEntity<AuthHttp.SuccessResponse<Versioned>> updateUnit(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable("id") String id, @RequestHeader(value = "If-Match", required = false) String match,
            @RequestBody JsonNode body, HttpServletRequest request) {
        return entity(service.updateUnit(actor, CatalogValidation.positiveId(id), CatalogValidation.version(match),
                CatalogValidation.unit(body), http.correlation(request)), "Unit updated.");
    }
    @PostMapping("/tax-rates")
    public ResponseEntity<AuthHttp.SuccessResponse<Versioned>> createTax(@AuthenticationPrincipal AuthPrincipal actor,
            @RequestBody JsonNode body, HttpServletRequest request) {
        return entity(service.createTax(actor, CatalogValidation.tax(body), http.correlation(request)), "Tax rate created.");
    }
    @PutMapping("/tax-rates/{id}")
    public ResponseEntity<AuthHttp.SuccessResponse<Versioned>> updateTax(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable("id") String id, @RequestHeader(value = "If-Match", required = false) String match,
            @RequestBody JsonNode body, HttpServletRequest request) {
        return entity(service.updateTax(actor, CatalogValidation.positiveId(id), CatalogValidation.version(match),
                CatalogValidation.tax(body), http.correlation(request)), "Tax rate updated.");
    }
    @PostMapping({"/categories/{id}/deactivate", "/brands/{id}/deactivate", "/units/{id}/deactivate", "/tax-rates/{id}/deactivate"})
    public ResponseEntity<AuthHttp.SuccessResponse<Versioned>> deactivateMaster(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable("id") String id, @RequestHeader(value = "If-Match", required = false) String match,
            @RequestBody(required = false) JsonNode body, HttpServletRequest request) {
        CatalogValidation.empty(body);
        return entity(service.deactivateMaster(actor, kind(request), CatalogValidation.positiveId(id),
                CatalogValidation.version(match), http.correlation(request)), "Catalogue record deactivated.");
    }
    @GetMapping("/products")
    public AuthHttp.SuccessResponse<Page<Product>> products(@AuthenticationPrincipal AuthPrincipal actor,
            @RequestParam MultiValueMap<String, String> parameters) {
        return http.success(service.listProducts(actor, CatalogValidation.query(parameters, Set.of("id", "sku", "name"))), "Products.");
    }
    @GetMapping("/products/{id}")
    public ResponseEntity<AuthHttp.SuccessResponse<Product>> product(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable("id") String id) {
        return entity(service.getProduct(actor, CatalogValidation.positiveId(id)), "Product.");
    }
    @PostMapping("/products")
    public ResponseEntity<AuthHttp.SuccessResponse<Product>> createProduct(@AuthenticationPrincipal AuthPrincipal actor,
            @RequestBody JsonNode body, HttpServletRequest request) {
        return entity(service.createProduct(actor, CatalogValidation.product(body), http.correlation(request)), "Product created.");
    }
    @PutMapping("/products/{id}")
    public ResponseEntity<AuthHttp.SuccessResponse<Product>> updateProduct(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable("id") String id, @RequestHeader(value = "If-Match", required = false) String match,
            @RequestBody JsonNode body, HttpServletRequest request) {
        return entity(service.updateProduct(actor, CatalogValidation.positiveId(id), CatalogValidation.version(match),
                CatalogValidation.product(body), http.correlation(request)), "Product updated.");
    }
    @PostMapping("/products/{id}/deactivate")
    public ResponseEntity<AuthHttp.SuccessResponse<Product>> deactivateProduct(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable("id") String id, @RequestHeader(value = "If-Match", required = false) String match,
            @RequestBody(required = false) JsonNode body, HttpServletRequest request) {
        CatalogValidation.empty(body);
        return entity(service.deactivateProduct(actor, CatalogValidation.positiveId(id), CatalogValidation.version(match),
                http.correlation(request)), "Product deactivated.");
    }
    private <T extends Versioned> ResponseEntity<AuthHttp.SuccessResponse<T>> entity(T value, String message) {
        return ResponseEntity.ok().eTag("\"" + value.version() + "\"").body(http.success(value, message));
    }
    private static Kind kind(HttpServletRequest request) {
        String[] segments = AuthBoundaryFilter.path(request).split("/");
        if (segments.length < 4) throw CatalogValidation.invalid();
        return switch (segments[3]) {
            case "categories" -> Kind.CATEGORY;
            case "brands" -> Kind.BRAND;
            case "units" -> Kind.UNIT;
            case "tax-rates" -> Kind.TAX_RATE;
            default -> throw CatalogValidation.invalid();
        };
    }
}
