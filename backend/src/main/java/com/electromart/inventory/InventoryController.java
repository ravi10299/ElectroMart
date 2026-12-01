package com.electromart.inventory;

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
import com.electromart.inventory.InventoryModels.*;

@RestController
@RequestMapping("/api/v1/inventory")
@ConditionalOnWebApplication(type=ConditionalOnWebApplication.Type.SERVLET)
public class InventoryController {
    private final InventoryService service;
    private final AuthHttp http;
    public InventoryController(InventoryService service, AuthHttp http) { this.service=service;this.http=http; }

    @GetMapping("/balances")
    public AuthHttp.SuccessResponse<Page<Balance>> balances(@AuthenticationPrincipal AuthPrincipal actor,
            @RequestParam MultiValueMap<String,String> params) {
        return http.success(service.balances(actor,InventoryValidation.balanceQuery(params)),"Stock balances.");
    }
    @GetMapping("/movements")
    public AuthHttp.SuccessResponse<Page<Movement>> movements(@AuthenticationPrincipal AuthPrincipal actor,
            @RequestParam MultiValueMap<String,String> params) {
        Query q=InventoryValidation.movementQuery(params);
        return http.success(service.movements(actor,
                CatalogValidation.positiveId(params.getFirst("productId")),q),"Stock movements.");
    }
    @PostMapping("/adjustments")
    public ResponseEntity<AuthHttp.SuccessResponse<CountResult>> count(@AuthenticationPrincipal AuthPrincipal actor,
            @RequestHeader(value="If-Match",required=false) String match,
            @RequestHeader(value="Idempotency-Key",required=false) String key,
            @RequestBody JsonNode body, @RequestParam MultiValueMap<String,String> params, HttpServletRequest request) {
        InventoryValidation.noQuery(params);
        CountResult result=service.count(actor,InventoryValidation.count(body),CatalogValidation.version(match),
                InventoryValidation.key(key),http.correlation(request));
        return ResponseEntity.ok().eTag("\"" + result.balanceVersion() + "\"")
                .body(http.success(result,result.replayed()?"Previously posted count.":"Physical stock count posted."));
    }
}
