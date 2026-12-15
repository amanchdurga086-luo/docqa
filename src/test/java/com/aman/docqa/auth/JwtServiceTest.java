package com.aman.docqa.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import javax.crypto.spec.SecretKeySpec;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.SignedJWT;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

class JwtServiceTest {

    private static final String VALID_SECRET = "test-jwt-secret-must-be-at-least-32-bytes-long";

    @Test
    void constructorRejectsShortSecretAndNonPositiveExpiry() {
        assertThatThrownBy(() -> new JwtService("too-short-secret", 60))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new JwtService(VALID_SECRET, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new JwtService(VALID_SECRET, -5))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void issueTokenCreatesValidHs256JwtDecodableByResourceServerDecoder() throws Exception {
        var jwtService = new JwtService(VALID_SECRET, 60);
        var userId = UUID.randomUUID();

        var token = jwtService.issueToken(userId);
        var signedJwt = SignedJWT.parse(token);

        assertThat(signedJwt.getHeader().getAlgorithm()).isEqualTo(JWSAlgorithm.HS256);
        assertThat(signedJwt.verify(new MACVerifier(VALID_SECRET.getBytes(StandardCharsets.UTF_8)))).isTrue();

        var claims = signedJwt.getJWTClaimsSet();
        assertThat(claims.getSubject()).isEqualTo(userId.toString());
        assertThat(claims.getIssueTime()).isNotNull();
        assertThat(claims.getExpirationTime()).isNotNull();
        assertThat(Instant.ofEpochMilli(claims.getExpirationTime().getTime()))
                .isEqualTo(Instant.ofEpochMilli(claims.getIssueTime().getTime()).plus(60, ChronoUnit.MINUTES));

        var secretKey = new SecretKeySpec(VALID_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        var decoder = NimbusJwtDecoder.withSecretKey(secretKey)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        var decoded = decoder.decode(token);
        assertThat(decoded.getSubject()).isEqualTo(userId.toString());
    }

    @Test
    void tokenSignedWithDifferentSecretIsRejectedByDecoder() {
        var jwtService = new JwtService(VALID_SECRET, 60);
        var token = jwtService.issueToken(UUID.randomUUID());

        var otherKey = new SecretKeySpec(
                "another-completely-different-32-byte-secret!".getBytes(StandardCharsets.UTF_8),
                "HmacSHA256");
        var decoder = NimbusJwtDecoder.withSecretKey(otherKey)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();

        assertThatThrownBy(() -> decoder.decode(token))
                .isInstanceOf(JwtException.class);
    }
}
