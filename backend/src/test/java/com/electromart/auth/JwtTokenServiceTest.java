package com.electromart.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.interfaces.RSAPrivateKey;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Date;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.oauth2.jwt.JwtException;

class JwtTokenServiceTest {
    private static final Instant NOW = Instant.parse("2026-11-30T00:00:00Z");
    private static final String SESSION = "ed012276-b18e-4b40-8d97-a30e655f4b98";
    private static final String ISSUER = "urn:electromart:test";
    @TempDir static Path directory;
    private static KeyPair keyPair;
    private static KeyPair otherKeyPair;
    private static String kid;
    private static AuthProperties properties;
    private AuthOperations operations;
    private JwtTokenService service;
    private AuthPrincipal principal;

    @BeforeAll static void keys() throws Exception {
        var generator = KeyPairGenerator.getInstance("RSA"); generator.initialize(3072);
        keyPair = generator.generateKeyPair(); otherKeyPair = generator.generateKeyPair();
        Path privateKey = directory.resolve("private.pem"), publicKey = directory.resolve("public.pem");
        writePem(privateKey, "PRIVATE KEY", keyPair.getPrivate().getEncoded());
        writePem(publicKey, "PUBLIC KEY", keyPair.getPublic().getEncoded());
        kid = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(keyPair.getPublic().getEncoded()));
        properties = new AuthProperties(privateKey.toString(), publicKey.toString(), ISSUER,
                "electromart-api", "http://localhost:8080", false, List.of());
    }
    @BeforeEach void setup() {
        operations = mock(AuthOperations.class);
        service = new JwtTokenService(properties, operations, Clock.fixed(NOW, ZoneOffset.UTC));
        principal = new AuthPrincipal(7, "operator", "Operator", 3, "ADMIN", List.of("users:read"),
                false, 2, SESSION, NOW.plusSeconds(604800));
    }

    @Test void issuedTokenHasRequiredClaimsAndFreshDatabaseAuthorization() {
        var access = service.issue(principal);
        var jwt = service.decode(access.accessToken());
        assertThat(access.expiresIn()).isEqualTo(900);
        assertThat(jwt.getExpiresAt()).isEqualTo(NOW.plusSeconds(900));
        assertThat(jwt.getHeaders()).containsEntry("alg", "RS256").containsEntry("typ", "at+jwt").containsEntry("kid", kid);
        assertThat(jwt.getClaims()).containsEntry("sub", "7").containsEntry("shop_id", "3").containsEntry("sid", SESSION);
        assertThat(jwt.getClaims()).doesNotContainKeys("password", "refreshToken", "permissions", "roles");
        when(operations.authenticate(7, SESSION, 3, 2)).thenReturn(principal);
        assertThat(service.authenticate(jwt)).isEqualTo(principal);
        verify(operations).authenticate(7, SESSION, 3, 2);
        assertThat(access.toString()).doesNotContain(access.accessToken());
    }
    @Test void accessExpiryIsClampedToAbsoluteSessionDeadline() {
        var shortSession = new AuthPrincipal(7, "operator", "Operator", 3, "ADMIN", List.of(),
                false, 2, SESSION, NOW.plusSeconds(60));
        assertThat(service.issue(shortSession).expiresIn()).isEqualTo(60);
        var expired = new AuthPrincipal(7, "operator", "Operator", 3, "ADMIN", List.of(),
                false, 2, SESSION, NOW);
        assertThatThrownBy(() -> service.issue(expired)).isInstanceOf(AuthFailure.class);
    }
    @Test void wrongIssuerAudienceMissingClaimsAndMalformedIdsAreRejected() throws Exception {
        List<Consumer<JWTClaimsSet.Builder>> changes = List.of(
                c -> c.issuer("urn:another"), c -> c.audience(List.of("electromart-api", "another-api")),
                c -> c.subject("0"), c -> c.subject("9999999999999999999"),
                c -> c.claim("shop_id", "01"), c -> c.claim("sid", "1-1-1-1-1"),
                c -> c.claim("security_version", -1L), c -> c.claim("security_version", 2.5),
                c -> c.claim("sid", null), c -> c.claim("security_version", null),
                c -> c.jwtID(null), c -> c.issueTime(null), c -> c.notBeforeTime(null), c -> c.expirationTime(null));
        for (var change : changes) {
            var claims = claims(); change.accept(claims);
            String token = sign(claims.build(), header(), keyPair);
            assertThatThrownBy(() -> service.decode(token)).isInstanceOf(JwtException.class);
        }
    }
    @Test void timestampSkewAndMaximumLifetimeAreEnforced() throws Exception {
        List<Consumer<JWTClaimsSet.Builder>> changes = List.of(
                c -> c.expirationTime(Date.from(NOW.minusSeconds(31))),
                c -> c.expirationTime(Date.from(NOW.plusSeconds(901))),
                c -> { c.issueTime(Date.from(NOW.plusSeconds(31))); c.notBeforeTime(Date.from(NOW.plusSeconds(31))); },
                c -> c.notBeforeTime(Date.from(NOW.minusSeconds(1))));
        for (var change : changes) {
            var claims = claims(); change.accept(claims);
            String token = sign(claims.build(), header(), keyPair);
            assertThatThrownBy(() -> service.decode(token)).isInstanceOf(JwtException.class);
        }
    }
    @Test void signatureAlgorithmTypeKidAndHeaderKeyUrlsCannotSelectTrust() throws Exception {
        var headers = List.of(
                new JWSHeader.Builder(JWSAlgorithm.RS256).type(new JOSEObjectType("JWT")).keyID(kid).build(),
                new JWSHeader.Builder(JWSAlgorithm.RS256).type(new JOSEObjectType("at+jwt")).keyID("unknown").build(),
                new JWSHeader.Builder(JWSAlgorithm.RS256).type(new JOSEObjectType("at+jwt")).keyID(kid)
                        .jwkURL(URI.create("https://example.invalid/keys")).build());
        for (var header : headers) {
            String token = sign(claims().build(), header, keyPair);
            assertThatThrownBy(() -> service.decode(token)).isInstanceOf(JwtException.class);
        }
        String wrongKey = sign(claims().build(), header(), otherKeyPair);
        assertThatThrownBy(() -> service.decode(wrongKey)).isInstanceOf(JwtException.class);
        var hmac = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256).type(new JOSEObjectType("at+jwt")).keyID(kid).build(), claims().build());
        hmac.sign(new MACSigner(new byte[32]));
        assertThatThrownBy(() -> service.decode(hmac.serialize())).isInstanceOf(JwtException.class);
        String unsigned = Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"none\"}".getBytes()) + ".e30.";
        assertThatThrownBy(() -> service.decode(unsigned)).isInstanceOf(JwtException.class);
    }
    @Test void missingOrMismatchedPrivateKeysFailStartup() throws Exception {
        var missing = new AuthProperties(directory.resolve("absent").toString(), properties.publicKey(), ISSUER,
                "electromart-api", "http://localhost:8080", false, List.of());
        assertThatThrownBy(() -> new JwtTokenService(missing, operations, Clock.systemUTC()))
                .isInstanceOf(IllegalStateException.class).hasMessage("Authentication signing keys are missing or invalid.");
        Path other = directory.resolve("other-public.pem"); writePem(other, "PUBLIC KEY", otherKeyPair.getPublic().getEncoded());
        var mismatched = new AuthProperties(properties.privateKey(), other.toString(), ISSUER,
                "electromart-api", "http://localhost:8080", false, List.of());
        assertThatThrownBy(() -> new JwtTokenService(mismatched, operations, Clock.systemUTC())).isInstanceOf(IllegalStateException.class);
    }
    @Test void insecureCookieConfigurationIsConfinedToExplicitLoopbackProfile() {
        var environment = new MockEnvironment().withProperty("server.address", "127.0.0.1");
        assertThatThrownBy(() -> properties.validate(environment)).isInstanceOf(IllegalStateException.class);
        environment.setActiveProfiles("local"); properties.validate(environment);
        environment.setProperty("server.address", "0.0.0.0");
        assertThatThrownBy(() -> properties.validate(environment)).isInstanceOf(IllegalStateException.class);
        var lanOrigin = new AuthProperties(properties.privateKey(), properties.publicKey(), ISSUER,
                "electromart-api", "http://192.168.1.5:8080", false, List.of());
        environment.setProperty("server.address", "127.0.0.1");
        assertThatThrownBy(() -> lanOrigin.validate(environment)).isInstanceOf(IllegalStateException.class);
    }
    private JWTClaimsSet.Builder claims() {
        return new JWTClaimsSet.Builder().issuer(ISSUER).audience("electromart-api").subject("7")
                .claim("sid", SESSION).claim("shop_id", "3").claim("security_version", 2L)
                .issueTime(Date.from(NOW)).notBeforeTime(Date.from(NOW)).expirationTime(Date.from(NOW.plusSeconds(900)))
                .jwtID(UUID.randomUUID().toString());
    }
    private JWSHeader header() { return new JWSHeader.Builder(JWSAlgorithm.RS256).type(new JOSEObjectType("at+jwt")).keyID(kid).build(); }
    private static String sign(JWTClaimsSet claims, JWSHeader header, KeyPair pair) throws Exception {
        var signed = new SignedJWT(header, claims); signed.sign(new RSASSASigner((RSAPrivateKey) pair.getPrivate())); return signed.serialize();
    }
    private static void writePem(Path path, String label, byte[] value) throws Exception {
        Files.writeString(path, "-----BEGIN " + label + "-----\n" + Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(value)
                + "\n-----END " + label + "-----\n");
    }
}
