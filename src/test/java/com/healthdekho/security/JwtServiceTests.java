package com.healthdekho.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.JwtException;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

class JwtServiceTests {

    private final byte[] signingKey = randomKey();
    private final JwtService jwtService = new JwtService(encode(signingKey));
    private final UUID customerId = UUID.randomUUID();

    @Test
    void validatesTheSignatureAndRejectsATokenSignedWithAnotherKey() {
        String token = jwtService.generateAccessToken(customerId, "customer@example.com");
        JwtService differentKey = new JwtService(encode(randomKey()));

        assertThat(jwtService.validateToken(token).getSubject()).isEqualTo(customerId.toString());
        assertThatThrownBy(() -> differentKey.validateToken(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsAnExpiredTokenWithoutClockSkewGrace() throws JOSEException {
        String token = sign(new JWTClaimsSet.Builder()
                .subject(customerId.toString())
                .issueTime(Date.from(Instant.now().minusSeconds(901)))
                .expirationTime(Date.from(Instant.now().minusSeconds(1)))
                .build());

        assertThatThrownBy(() -> jwtService.validateToken(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsASignedTokenWithoutAnExpiration() throws JOSEException {
        String token = sign(new JWTClaimsSet.Builder().subject(customerId.toString()).build());

        assertThatThrownBy(() -> jwtService.validateToken(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsMissingMalformedAndUndersizedSecrets() {
        for (String invalid : new String[]{"", "%%%invalid%%%", encode(new byte[31])}) {
            assertThatThrownBy(() -> new JwtService(invalid))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("JWT_SECRET");
        }
    }

    private String sign(JWTClaimsSet claims) throws JOSEException {
        SignedJWT token = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        token.sign(new MACSigner(signingKey));
        return token.serialize();
    }

    private static byte[] randomKey() {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        return key;
    }

    private static String encode(byte[] key) {
        return Base64.getEncoder().encodeToString(key);
    }
}
