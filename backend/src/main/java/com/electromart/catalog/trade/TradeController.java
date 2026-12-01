package com.electromart.catalog.trade;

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
import com.electromart.catalog.trade.TradeModels.*;

@RestController
@RequestMapping("/api/v1")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class TradeController {
    private final TradeService service;
    private final AuthHttp http;
    public TradeController(TradeService service, AuthHttp http) { this.service = service; this.http = http; }

    @GetMapping("/products/{id}/selling-details")
    public ResponseEntity<AuthHttp.SuccessResponse<SellingDetails>> sellingDetails(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable("id") String id, @RequestParam MultiValueMap<String, String> parameters) {
        TradeValidation.noQuery(parameters);
        SellingDetails value = service.sellingDetails(actor, CatalogValidation.positiveId(id));
        return entity(value, value.version(), "Product selling configuration.");
    }

    @PutMapping("/products/{id}/prices")
    public ResponseEntity<AuthHttp.SuccessResponse<SellingDetails>> prices(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable("id") String id, @RequestHeader(value = "If-Match", required = false) String match,
            @RequestBody JsonNode body, @RequestParam MultiValueMap<String, String> parameters, HttpServletRequest request) {
        TradeValidation.noQuery(parameters);
        SellingDetails value = service.setPrices(actor, CatalogValidation.positiveId(id), CatalogValidation.version(match),
                TradeValidation.price(body), http.correlation(request));
        return entity(value, value.version(), "Selling prices saved.");
    }

    @GetMapping("/products/{id}/prices/history")
    public ResponseEntity<AuthHttp.SuccessResponse<TradePage<PriceRevision>>> history(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable("id") String id, @RequestParam MultiValueMap<String, String> parameters) {
        TradePage<PriceRevision> value = service.history(actor, CatalogValidation.positiveId(id), TradeValidation.query(parameters, false));
        return entity(value, value.version(), "Selling price history.");
    }

    @GetMapping("/products/{id}/barcodes")
    public ResponseEntity<AuthHttp.SuccessResponse<TradePage<BarcodeRecord>>> barcodes(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable("id") String id, @RequestParam MultiValueMap<String, String> parameters) {
        TradePage<BarcodeRecord> value = service.barcodes(actor, CatalogValidation.positiveId(id), TradeValidation.query(parameters, true));
        return entity(value, value.version(), "Product barcode identifiers.");
    }

    @PostMapping("/products/{id}/barcodes")
    public ResponseEntity<AuthHttp.SuccessResponse<BarcodeMutation>> assign(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable("id") String id, @RequestHeader(value = "If-Match", required = false) String match,
            @RequestBody JsonNode body, @RequestParam MultiValueMap<String, String> parameters, HttpServletRequest request) {
        TradeValidation.noQuery(parameters);
        BarcodeMutation value = service.assignBarcode(actor, CatalogValidation.positiveId(id), CatalogValidation.version(match),
                TradeValidation.barcode(body), http.correlation(request));
        return entity(value, value.version(), "Barcode identifier assigned.");
    }

    @PostMapping("/products/{id}/barcodes/{barcodeId}/deactivate")
    public ResponseEntity<AuthHttp.SuccessResponse<BarcodeMutation>> deactivate(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable("id") String id, @PathVariable("barcodeId") String barcodeId,
            @RequestHeader(value = "If-Match", required = false) String match, @RequestBody JsonNode body,
            @RequestParam MultiValueMap<String, String> parameters, HttpServletRequest request) {
        TradeValidation.noQuery(parameters);
        BarcodeMutation value = service.deactivateBarcode(actor, CatalogValidation.positiveId(id), CatalogValidation.positiveId(barcodeId),
                CatalogValidation.version(match), TradeValidation.deactivate(body), http.correlation(request));
        return entity(value, value.version(), "Barcode identifier deactivated.");
    }

    @GetMapping("/barcodes/lookup")
    public ResponseEntity<AuthHttp.SuccessResponse<BarcodeLookup>> lookup(@AuthenticationPrincipal AuthPrincipal actor,
            @RequestParam MultiValueMap<String, String> parameters) {
        BarcodeLookup value = service.lookup(actor, TradeValidation.lookup(parameters));
        return entity(value, value.sellingDetails().version(), "Barcode product.");
    }

    private <T> ResponseEntity<AuthHttp.SuccessResponse<T>> entity(T value, String version, String message) {
        return ResponseEntity.ok().eTag("\"" + version + "\"").body(http.success(value, message));
    }
}
