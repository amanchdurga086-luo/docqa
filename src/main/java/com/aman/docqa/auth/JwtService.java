package com.aman.docqa.auth;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.UUID;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class JwtService {

    private static final int MINIMUM_HS256_SECRET_BYTES = 32;

    private final byte[] signingSecret;
    private final long expiryMinutes;

    public JwtService(
            @Value("${app.jwt.secret}") String secret,
            @Value("${app.jwt.expiry-minutes}") long expiryMinutes) {
        this.signingSecret = secret.getBytes(StandardCharsets.UTF_8);
        if (signingSecret.length < MINIMUM_HS256_SECRET_BYTES) {
            throw new IllegalArgumentException("JWT secret must contain at least 32 UTF-8 bytes.");
        }
        if (expiryMinutes <= 0) {
            throw new IllegalArgumentException("JWT expiry must be positive.");
        }
        this.expiryMinutes = expiryMinutes;
    }

    public String issueToken(UUID userId) {
        var issuedAt = Instant.now();
        var claims = new JWTClaimsSet.Builder()
                .subject(userId.toString())
                .issueTime(Date.from(issuedAt))
                .expirationTime(Date.from(issuedAt.plus(expiryMinutes, ChronoUnit.MINUTES)))
                .build();
        var token = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);

        try {
            token.sign(new MACSigner(signingSecret));
            return token.serialize();
        }
        catch (JOSEException exception) {
            throw new IllegalStateException("Unable to sign JWT.", exception);
        }
    }

    public long getExpiryMinutes() {
        return expiryMinutes;
    }
}
