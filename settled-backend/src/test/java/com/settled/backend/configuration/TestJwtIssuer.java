package com.settled.backend.configuration;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import lombok.SneakyThrows;

public class TestJwtIssuer {

    public static final String ISSUER = "http://localhost:8180/realms/settled";

    private final RSAKey key = generateKey();

    @SneakyThrows
    private static RSAKey generateKey() {
        return new RSAKeyGenerator(2048).keyID("test-key").generate();
    }

    public String jwks() {
        return new JWKSet(key.toPublicJWK()).toString();
    }

    @SneakyThrows
    public String token(String audience, Instant expiresAt, List<String> roles) {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .subject("test-user")
                .audience(audience)
                .issueTime(Date.from(Instant.now()))
                .expirationTime(Date.from(expiresAt))
                .claim("realm_access", Map.of("roles", roles))
                .build();
        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(), claims);
        jwt.sign(new RSASSASigner(key));
        return jwt.serialize();
    }
}
