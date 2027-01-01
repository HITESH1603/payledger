package com.hitesh.payledger.auth.security;

import com.hitesh.payledger.auth.User;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import java.security.interfaces.RSAPrivateKey;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtService {

    private final RSAPrivateKey privateKey;
    private final String issuer;
    private final long accessTokenExpiration;

    public JwtService(
            RSAPrivateKey privateKey,
            @Value("${app.jwt.issuer}") String issuer,
            @Value("${app.jwt.access-token-expiration}") long accessTokenExpiration
    ) {
        this.privateKey = privateKey;
        this.issuer = issuer;
        this.accessTokenExpiration = accessTokenExpiration;
    }

    public String generateAccessToken(User user) {
        try {
            Instant now = Instant.now();
            Instant expiry = now.plusMillis(accessTokenExpiration);

            JWTClaimsSet claims = new JWTClaimsSet.Builder()
                    .issuer(issuer)
                    .subject(user.getId().toString())
                    .claim("email", user.getEmail())
                    .claim("role", user.getRole().name())
                    .issueTime(Date.from(now))
                    .expirationTime(Date.from(expiry))
                    .jwtID(UUID.randomUUID().toString())
                    .build();

            SignedJWT signedJWT = new SignedJWT(
                    new JWSHeader(JWSAlgorithm.RS256),
                    claims
            );

            signedJWT.sign(new RSASSASigner(privateKey));

            return signedJWT.serialize();

        } catch (JOSEException exception) {
            throw new IllegalStateException("Could not generate access token", exception);
        }
    }
}