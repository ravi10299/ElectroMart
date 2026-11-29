package com.electromart.auth;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.proc.DefaultJOSEObjectTypeVerifier;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/** No network key discovery: only operator-configured public keys are trusted. */
public final class JwtTokenService implements JwtDecoder {
    private final AuthProperties properties;
    private final AuthOperations operations;
    private final Clock clock;
    private final NimbusJwtEncoder encoder;
    private final NimbusJwtDecoder decoder;
    private final String signingKeyId;
    private final Set<String> trustedKeyIds;

    public JwtTokenService(AuthProperties properties, AuthOperations operations, Clock clock) {
        this.properties = properties; this.operations = operations; this.clock = clock;
        try {
            KeyFactory factory = KeyFactory.getInstance("RSA");
            RSAPrivateKey privateKey = (RSAPrivateKey) factory.generatePrivate(new PKCS8EncodedKeySpec(
                    pem(properties.privateKey(), "PRIVATE KEY")));
            RSAPublicKey publicKey = readPublic(factory, properties.publicKey());
            if (privateKey.getModulus().bitLength() < 3072 || !privateKey.getModulus().equals(publicKey.getModulus())) {
                throw new IllegalArgumentException();
            }
            Signature probe = Signature.getInstance("SHA256withRSA");
            byte[] probeInput = "ElectroMart signing-key startup check".getBytes(StandardCharsets.US_ASCII);
            probe.initSign(privateKey); probe.update(probeInput);
            byte[] signature = probe.sign();
            probe.initVerify(publicKey); probe.update(probeInput);
            if (!probe.verify(signature)) throw new IllegalArgumentException();
            signingKeyId = keyId(publicKey);
            RSAKey signing = new RSAKey.Builder(publicKey).privateKey(privateKey).keyID(signingKeyId).build();
            encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(signing)));
            List<JWK> verification = new ArrayList<>();
            verification.add(signing.toPublicJWK());
            for (String path : properties.verificationKeys()) {
                if (path.isBlank()) continue;
                RSAPublicKey key = readPublic(factory, path);
                verification.add(new RSAKey.Builder(key).keyID(keyId(key)).build());
            }
            trustedKeyIds = verification.stream().map(JWK::getKeyID).collect(java.util.stream.Collectors.toUnmodifiableSet());
            var processor = new DefaultJWTProcessor<SecurityContext>();
            processor.setJWSTypeVerifier(new DefaultJOSEObjectTypeVerifier<>(new JOSEObjectType("at+jwt")));
            processor.setJWSKeySelector(new JWSVerificationKeySelector<>(JWSAlgorithm.RS256,
                    new ImmutableJWKSet<>(new JWKSet(verification))));
            // Spring's explicit validator below owns all claim/time checks using the injected clock.
            processor.setJWTClaimsSetVerifier((claims, context) -> { });
            decoder = new NimbusJwtDecoder(processor);
            decoder.setJwtValidator(this::validate);
        }
        catch (Exception ex) {
            throw new IllegalStateException("Authentication signing keys are missing or invalid.");
        }
    }

    public AccessToken issue(AuthPrincipal principal) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        Instant expiry = principal.sessionExpiresAt().truncatedTo(ChronoUnit.SECONDS);
        if (expiry.isAfter(now.plusSeconds(900))) expiry = now.plusSeconds(900);
        if (!expiry.isAfter(now)) throw AuthFailure.unauthenticated();
        var claims = JwtClaimsSet.builder().issuer(properties.issuer()).audience(List.of(properties.audience()))
                .subject(Long.toString(principal.userId())).issuedAt(now).notBefore(now).expiresAt(expiry)
                .id(UUID.randomUUID().toString()).claim("sid", principal.sessionId())
                .claim("shop_id", Long.toString(principal.shopId()))
                .claim("security_version", principal.securityVersion()).build();
        var header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(signingKeyId).type("at+jwt").build();
        String encoded = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new AccessToken(encoded, "Bearer", Duration.between(now, expiry).getSeconds(), expiry);
    }

    @Override public Jwt decode(String token) { return decoder.decode(token); }

    public AuthPrincipal authenticate(Jwt jwt) {
        return operations.authenticate(decimal(jwt.getSubject()), jwt.getClaimAsString("sid"),
                decimal(jwt.getClaimAsString("shop_id")), ((Number) jwt.getClaim("security_version")).longValue());
    }

    private OAuth2TokenValidatorResult validate(Jwt jwt) {
        try {
            if (!"RS256".equals(jwt.getHeaders().get("alg")) || !"at+jwt".equals(jwt.getHeaders().get("typ"))
                    || !trustedKeyIds.contains(jwt.getHeaders().get("kid"))
                    || jwt.getHeaders().containsKey("jku") || jwt.getHeaders().containsKey("x5u")
                    || jwt.getHeaders().containsKey("jwk") || jwt.getHeaders().containsKey("x5c")
                    || jwt.getHeaders().containsKey("crit")
                    || !properties.issuer().equals(jwt.getClaimAsString("iss"))
                    || !List.of(properties.audience()).equals(jwt.getAudience())) throw new IllegalArgumentException();
            decimal(jwt.getSubject()); decimal(jwt.getClaimAsString("shop_id"));
            canonicalUuid(jwt.getClaimAsString("sid")); canonicalUuid(jwt.getId());
            Object version = jwt.getClaim("security_version");
            if (!(version instanceof Long || version instanceof Integer) || ((Number) version).longValue() < 0) {
                throw new IllegalArgumentException();
            }
            Instant now = clock.instant();
            Instant issued = jwt.getIssuedAt(), start = jwt.getNotBefore(), expiry = jwt.getExpiresAt();
            if (issued == null || start == null || expiry == null || !issued.equals(start)
                    || !expiry.isAfter(issued) || expiry.isAfter(issued.plusSeconds(900))
                    || issued.isAfter(now.plusSeconds(30)) || start.isAfter(now.plusSeconds(30))
                    || !expiry.plusSeconds(30).isAfter(now)) throw new IllegalArgumentException();
            return OAuth2TokenValidatorResult.success();
        }
        catch (RuntimeException ex) {
            return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Invalid access token.", null));
        }
    }

    private static long decimal(String value) {
        if (value == null || !value.matches("[1-9][0-9]{0,18}")) throw new IllegalArgumentException();
        return Long.parseLong(value);
    }
    private static void canonicalUuid(String value) {
        if (value == null || !UUID.fromString(value).toString().equals(value)) throw new IllegalArgumentException();
    }
    private static byte[] pem(String path, String label) throws Exception {
        Path file = Path.of(path);
        if (Files.size(file) > 16384) throw new IllegalArgumentException();
        String text = Files.readString(file, StandardCharsets.US_ASCII).trim();
        String start = "-----BEGIN " + label + "-----", end = "-----END " + label + "-----";
        if (!text.startsWith(start) || !text.endsWith(end)) throw new IllegalArgumentException();
        return Base64.getMimeDecoder().decode(text.substring(start.length(), text.length() - end.length()));
    }
    private static RSAPublicKey readPublic(KeyFactory factory, String path) throws Exception {
        RSAPublicKey key = (RSAPublicKey) factory.generatePublic(new X509EncodedKeySpec(pem(path, "PUBLIC KEY")));
        if (key.getModulus().bitLength() < 3072) throw new IllegalArgumentException();
        return key;
    }
    private static String keyId(RSAPublicKey key) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(key.getEncoded()));
    }
    public record AccessToken(String accessToken, String tokenType, long expiresIn, Instant expiresAt) {
        @Override public String toString() { return "AccessToken[redacted]"; }
    }
}
