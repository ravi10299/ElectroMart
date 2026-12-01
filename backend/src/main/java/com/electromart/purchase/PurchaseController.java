package com.electromart.purchase;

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
import com.electromart.purchase.PurchaseModels.*;

@RestController
@RequestMapping("/api/v1/purchases/receipts")
@ConditionalOnWebApplication(type=ConditionalOnWebApplication.Type.SERVLET)
public class PurchaseController {
    private final PurchaseService service;
    private final AuthHttp http;
    public PurchaseController(PurchaseService service,AuthHttp http) {this.service=service;this.http=http;}

    @GetMapping
    public AuthHttp.SuccessResponse<Page<Summary>> list(@AuthenticationPrincipal AuthPrincipal actor,
            @RequestParam MultiValueMap<String,String> params) {
        return http.success(service.list(actor,PurchaseValidation.query(params)),"Received goods.");
    }
    @GetMapping("/{id}")
    public AuthHttp.SuccessResponse<Receipt> get(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable String id,@RequestParam MultiValueMap<String,String> params) {
        PurchaseValidation.noQuery(params);
        return http.success(service.get(actor,CatalogValidation.positiveId(id)),"Goods receipt details.");
    }
    @PostMapping
    public ResponseEntity<AuthHttp.SuccessResponse<Receipt>> post(@AuthenticationPrincipal AuthPrincipal actor,
            @RequestHeader(value="Idempotency-Key",required=false) String key,
            @RequestBody JsonNode body,@RequestParam MultiValueMap<String,String> params,HttpServletRequest request) {
        PurchaseValidation.noQuery(params);
        Receipt result=service.post(actor,PurchaseValidation.receipt(body),PurchaseValidation.key(key),
                http.correlation(request));
        return ResponseEntity.ok().body(http.success(result,
                result.replayed()?"Previously posted goods receipt.":"Goods received and stock increased."));
    }
}
