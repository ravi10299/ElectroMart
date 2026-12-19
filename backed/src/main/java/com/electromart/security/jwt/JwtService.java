package com.electromart.security.jwt;

import com.electromart.user.entity.AppUser;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class JwtService {

    private final JwtEncoder jwtEncoder;

    private final String issuer;

    private final String audience;

    private final long expiration;

    public JwtService(
            JwtEncoder jwtEncoder,
            @Value("${app.jwt.issuer}") String issuer,
            @Value("${app.jwt.audience}") String audience,
            @Value("${app.jwt.expiration}") long expiration) {

        this.jwtEncoder = jwtEncoder;
        this.issuer = issuer;
        this.audience = audience;
        this.expiration = expiration;
    }

    public String generateToken(AppUser user) {

        Instant now = Instant.now();

        JwtClaimsSet claims = JwtClaimsSet.builder()

                .issuer(issuer)

                .subject(user.getId().toString())

                .audience(List.of(audience))

                .issuedAt(now)

                .expiresAt(now.plusSeconds(expiration))

                .id(UUID.randomUUID().toString())

                .claim("shopId", user.getShop().getId())

                .claim(
                        "roles",
                        List.of(user.getRole().name())
                )

                .build();

        JwsHeader header = JwsHeader
                .with(MacAlgorithm.HS256)
                .type("JWT")
                .build();

        return jwtEncoder.encode(
                JwtEncoderParameters.from(header, claims)
        ).getTokenValue();
    }

    public long getExpiration() {

        return expiration;
    }
}