package com.electromart.supplier;

import java.util.Locale;
import java.util.Set;
import org.springframework.util.MultiValueMap;
import tools.jackson.databind.JsonNode;
import com.electromart.auth.AuthFailure;
import com.electromart.supplier.SupplierModels.*;

/** Strict supplier input; GSTIN format is stored as given, not authenticated against a registry. */
public final class SupplierValidation {
    private SupplierValidation() { }
    public static SupplierInput input(JsonNode body) {
        if (body == null || !body.isObject() || !Set.of("name","phone","gstin","address").containsAll(body.propertyNames())) {
            throw invalid();
        }
        String name = required(body, "name").strip();
        if (name.isEmpty() || !clean(name) || name.codePointCount(0,name.length()) > 200) throw invalid();
        String phone = optional(body, "phone",30);
        if (phone != null && !phone.matches("[+0-9() ./-]{7,30}")) throw invalid();
        String gstin = optional(body, "gstin",15);
        if (gstin != null) {
            gstin=gstin.toUpperCase(Locale.ROOT);
            if (!gstin.matches("[A-Z0-9]{15}")) throw invalid();
        }
        String address = optional(body, "address",500);
        return new SupplierInput(name,phone,gstin,address);
    }

    public static Query query(MultiValueMap<String,String> params) {
        if (!Set.of("page","size","search","active").containsAll(params.keySet())
                || params.values().stream().anyMatch(v->v==null||v.size()!=1)) throw invalid();
        String search=params.getFirst("search");
        search=search==null?"":search.strip();
        if (search.codePointCount(0,search.length())>100 || !clean(search)) throw invalid();
        String status=params.getFirst("active");
        if (status!=null && !Set.of("true","false").contains(status)) throw invalid();
        return new Query(integer(params.getFirst("page"),0,0,10000),
                integer(params.getFirst("size"),20,1,100),search,status==null?null:Boolean.valueOf(status));
    }
    public static void empty(JsonNode body) {
        if (body!=null && (!body.isObject() || !body.propertyNames().isEmpty())) throw invalid();
    }
    public static void noQuery(MultiValueMap<String,String> params) {
        if(!params.isEmpty()) throw invalid();
    }
    private static String required(JsonNode body,String key) {
        JsonNode value=body.get(key);
        if(value==null || !value.isString()) throw invalid();
        return value.asString();
    }
    private static String optional(JsonNode body,String key,int max) {
        JsonNode value=body.get(key);
        if(value==null || value.isNull()) return null;
        if(!value.isString()) throw invalid();
        String result=value.asString().strip();
        if(result.isEmpty()) return null;
        if(result.codePointCount(0,result.length())>max || !clean(result)) throw invalid();
        return result;
    }
    private static int integer(String raw,int fallback,int min,int max) {
        if(raw==null) return fallback;
        if(!raw.matches("0|[1-9][0-9]{0,4}")) throw invalid();
        int parsed=Integer.parseInt(raw);
        if(parsed<min || parsed>max) throw invalid();
        return parsed;
    }
    private static boolean clean(String value) {
        for(int i=0;i<value.length();i++) {
            char c=value.charAt(i);
            if(Character.isISOControl(c)) return false;
            if(Character.isHighSurrogate(c)) {
                if(++i>=value.length() || !Character.isLowSurrogate(value.charAt(i))) return false;
            } else if(Character.isLowSurrogate(c)) return false;
        }
        return true;
    }
    public static AuthFailure invalid() { return new AuthFailure(400,"INVALID_REQUEST",
            "Check the supplier name, phone, GSTIN format and address."); }
}
