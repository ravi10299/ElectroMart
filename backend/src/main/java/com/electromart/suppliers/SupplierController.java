package com.electromart.suppliers;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;
import com.electromart.auth.AuthPrincipal;
import com.electromart.auth.web.AuthHttp;
import com.electromart.catalog.CatalogValidation;
import com.electromart.suppliers.SupplierModels.*;

/** Registered in the same exact route-security allowlist as catalogue writes. */
@RestController
@RequestMapping("/api/v1/suppliers")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class SupplierController {
    private final SupplierService service;
    private final AuthHttp http;
    public SupplierController(SupplierService service, AuthHttp http) {
        this.service = service; this.http = http;
    }
    @GetMapping
    public AuthHttp.SuccessResponse<Page> list(@AuthenticationPrincipal AuthPrincipal actor,
            @RequestParam MultiValueMap<String,String> parameters) {
        return http.success(service.list(actor, SupplierValidation.query(parameters)), "Suppliers.");
    }
    @GetMapping("/{id}")
    public ResponseEntity<AuthHttp.SuccessResponse<Supplier>> get(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable String id, @RequestParam MultiValueMap<String,String> parameters) {
        if (!parameters.isEmpty()) throw SupplierValidation.invalid();
        return entity(service.get(actor, CatalogValidation.positiveId(id)), "Supplier.");
    }
    @PostMapping
    public ResponseEntity<AuthHttp.SuccessResponse<Supplier>> create(@AuthenticationPrincipal AuthPrincipal actor,
            @RequestBody JsonNode body, @RequestParam MultiValueMap<String,String> parameters, HttpServletRequest request) {
        if (!parameters.isEmpty()) throw SupplierValidation.invalid();
        return entity(service.create(actor, SupplierValidation.input(body), http.correlation(request)), "Supplier created.");
    }
    @PutMapping("/{id}")
    public ResponseEntity<AuthHttp.SuccessResponse<Supplier>> update(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable String id, @RequestHeader(value="If-Match",required=false) String match,
            @RequestBody JsonNode body, @RequestParam MultiValueMap<String,String> parameters, HttpServletRequest request) {
        if (!parameters.isEmpty()) throw SupplierValidation.invalid();
        return entity(service.update(actor, CatalogValidation.positiveId(id), CatalogValidation.version(match),
                SupplierValidation.input(body), http.correlation(request)), "Supplier updated.");
    }
    @PostMapping("/{id}/deactivate")
    public ResponseEntity<AuthHttp.SuccessResponse<Supplier>> deactivate(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable String id, @RequestHeader(value="If-Match",required=false) String match,
            @RequestBody(required=false) JsonNode body, @RequestParam MultiValueMap<String,String> parameters,
            HttpServletRequest request) {
        if (!parameters.isEmpty()) throw SupplierValidation.invalid();
        SupplierValidation.empty(body);
        return entity(service.deactivate(actor, CatalogValidation.positiveId(id),
                CatalogValidation.version(match), http.correlation(request)), "Supplier deactivated.");
    }
    private ResponseEntity<AuthHttp.SuccessResponse<Supplier>> entity(Supplier supplier, String message) {
        return ResponseEntity.ok().eTag("\"" + supplier.version() + "\"").body(http.success(supplier, message));
    }
}
