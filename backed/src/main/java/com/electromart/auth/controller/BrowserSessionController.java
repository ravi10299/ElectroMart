package com.electromart.auth.controller;

import com.electromart.security.service.CurrentUserAccessService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.regex.Pattern;

@RestController
@RequestMapping(BrowserSessionController.PATH)
public class BrowserSessionController {
    public static final String PATH = "/api/v1/browser-session";
    public static final String TAB = "X-ElectroMart-Tab";
    private static final Pattern TAB_ID = Pattern.compile("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}");

    private final CurrentUserAccessService access;
    private final String origin;

    public BrowserSessionController(CurrentUserAccessService access,
                                    @Value("${electromart.frontend-origin:http://localhost:4200}") String origin) {
        this.access = access;
        this.origin = origin;
    }

    public static String cookieName(String tab) {
        return tab != null && TAB_ID.matcher(tab).matches() ? "EM_SESSION_" + tab : null;
    }

    private ResponseCookie cookie(String name, String value, long seconds) {
        return ResponseCookie.from(name, value).path(PATH)
                .httpOnly(true).secure(true).sameSite("Strict").maxAge(seconds).build();
    }

    public record RestoredSession(String accessToken, long expiresAt) {}

    @PostMapping
    @Transactional(readOnly = true)
    public ResponseEntity<Void> remember(@AuthenticationPrincipal Jwt jwt,
                                         @RequestHeader("Origin") String source, @RequestHeader(TAB) String tab) {
        if (!origin.equals(source)) return ResponseEntity.status(403).build();
        String name = cookieName(tab);
        if (name == null) return ResponseEntity.badRequest().build();
        if (jwt == null || jwt.getExpiresAt() == null) return ResponseEntity.status(401).build();
        access.requireActiveUser(jwt);
        long seconds = jwt.getExpiresAt().getEpochSecond() - Instant.now().getEpochSecond();
        if (seconds <= 0) return ResponseEntity.status(401).build();
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE, cookie(name, jwt.getTokenValue(), seconds).toString()).build();
    }

    @GetMapping
    @Transactional(readOnly = true)
    public ResponseEntity<RestoredSession> restore(@AuthenticationPrincipal Jwt jwt,
                                                   @RequestHeader(TAB) String tab) {
        if (cookieName(tab) == null) return ResponseEntity.badRequest().build();
        if (jwt == null || jwt.getExpiresAt() == null || !jwt.getExpiresAt().isAfter(Instant.now()))
            return ResponseEntity.status(401).build();
        access.requireActiveUser(jwt);
        // Reuse the original token in memory. Never mint or extend a token on reload.
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new RestoredSession(jwt.getTokenValue(), jwt.getExpiresAt().toEpochMilli()));
    }

    @DeleteMapping
    public ResponseEntity<Void> forget(@RequestHeader("Origin") String source,
                                       @RequestHeader(TAB) String tab) {
        if (!origin.equals(source)) return ResponseEntity.status(403).build();
        String name = cookieName(tab);
        if (name == null) return ResponseEntity.badRequest().build();
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE, cookie(name, "", 0).toString()).build();
    }
}