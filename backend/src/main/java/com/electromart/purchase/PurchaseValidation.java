package com.electromart.purchase;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.util.MultiValueMap;
import tools.jackson.databind.JsonNode;
import com.electromart.auth.AuthFailure;
import com.electromart.catalog.CatalogValidation;
import com.electromart.inventory.InventoryValidation;
import com.electromart.purchase.PurchaseModels.*;

/** Only explicit goods-receipt fields; server calculates totals and derives shop/actor. */
public final class PurchaseValidation {
    private PurchaseValidation() { }
    public static ReceiptInput receipt(JsonNode body) {
        if(body==null || !body.isObject() || !body.propertyNames().equals(
                Set.of("supplierId","documentReference","documentDate","items")))throw invalid();
        long supplier=CatalogValidation.positiveId(string(body.get("supplierId")));
        String reference=string(body.get("documentReference")).strip();
        if(reference.isBlank() || !clean(reference) || reference.codePointCount(0,reference.length())>100)throw invalid();
        String rawDate=string(body.get("documentDate"));
        if(!rawDate.matches("[1-9][0-9]{3}-[0-9]{2}-[0-9]{2}"))throw invalid();
        LocalDate documentDate;
        try { documentDate=LocalDate.parse(rawDate); }
        catch(DateTimeParseException error) { throw invalid(); }
        if(documentDate.isBefore(LocalDate.of(2000,1,1)))throw invalid();
        JsonNode entries=body.get("items");
        if(entries==null||!entries.isArray()||entries.size()<1||entries.size()>50)throw invalid();
        Set<Long> unique=new HashSet<>();
        List<LineInput> lines=new ArrayList<>();
        for(JsonNode entry:entries) {
            if(!entry.isObject() || !entry.propertyNames().equals(Set.of("productId","quantity","unitCost")))throw invalid();
            long productId=CatalogValidation.positiveId(string(entry.get("productId")));
            if(!unique.add(productId))throw new AuthFailure(400,"DUPLICATE_PRODUCT",
                    "Enter a product only once in a receipt; combine its quantities.");
            BigDecimal quantity=InventoryValidation.quantity(string(entry.get("quantity")));
            if(quantity.signum()<=0 || quantity.compareTo(new BigDecimal("999999999.999999"))>0)throw invalid();
            String cost=string(entry.get("unitCost"));
            if(!cost.matches("(0|[1-9][0-9]{0,9})(\\.[0-9]{1,4})?"))throw invalid();
            lines.add(new LineInput(productId,quantity,new BigDecimal(cost).setScale(4)));
        }
        return new ReceiptInput(supplier,reference,documentDate,lines);
    }
    public static Query query(MultiValueMap<String,String> params) {
        if(!Set.of("page","size","search").containsAll(params.keySet())
                || params.values().stream().anyMatch(v->v==null||v.size()!=1))throw invalid();
        String search=params.getFirst("search");
        search=search==null?"":search.strip();
        if(search.codePointCount(0,search.length())>100 || !clean(search))throw invalid();
        return new Query(number(params.getFirst("page"),0,0,10000),
                number(params.getFirst("size"),20,1,100),search);
    }
    public static void noQuery(MultiValueMap<String,String> params) {
        if(!params.isEmpty())throw invalid();
    }
    public static String key(String raw) { return InventoryValidation.key(raw); }
    private static String string(JsonNode node) {
        if(node==null||!node.isString())throw invalid();
        return node.asString();
    }
    private static int number(String raw,int fallback,int min,int max) {
        if(raw==null)return fallback;
        if(!raw.matches("0|[1-9][0-9]{0,4}"))throw invalid();
        int n=Integer.parseInt(raw);
        if(n<min||n>max)throw invalid();
        return n;
    }
    private static boolean clean(String value) {
        for(int i=0;i<value.length();i++) {
            char c=value.charAt(i);
            if(Character.isISOControl(c))return false;
            if(Character.isHighSurrogate(c)) {
                if(++i>=value.length()||!Character.isLowSurrogate(value.charAt(i)))return false;
            } else if(Character.isLowSurrogate(c))return false;
        }
        return true;
    }
    public static AuthFailure invalid() {
        return new AuthFailure(400,"INVALID_REQUEST","Check supplier, document reference/date, products, quantities and costs.");
    }
}
