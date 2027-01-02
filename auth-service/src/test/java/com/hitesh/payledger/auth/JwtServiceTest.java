package com.hitesh.payledger.auth;

import com.hitesh.payledger.auth.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;

import static org.junit.jupiter.api.Assertions.*;

class JwtServiceTest {

    @Test
    void generatesAndVerifiesAccessToken() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair keyPair = generator.generateKeyPair();

        RSAPrivateKey privateKey =
                (RSAPrivateKey) keyPair.getPrivate();

        RSAPublicKey publicKey =
                (RSAPublicKey) keyPair.getPublic();

        String issuer = "payledger-auth";

        JwtService jwtService = new JwtService(
                privateKey,
                issuer,
                900000
        );

        User user = new User();
        user.setEmail("test@example.com");
        user.setPasswordHash("test-hash");
        user.onCreate();

        String token = jwtService.generateAccessToken(user);

        NimbusJwtDecoder decoder = NimbusJwtDecoder
                .withPublicKey(publicKey)
                .build();

        Jwt decodedJwt = decoder.decode(token);

        assertEquals(issuer, decodedJwt.getClaimAsString("iss"));
        assertEquals(user.getId().toString(), decodedJwt.getSubject());
        assertEquals("test@example.com", decodedJwt.getClaimAsString("email"));
        assertEquals("USER", decodedJwt.getClaimAsString("role"));
        assertNotNull(decodedJwt.getExpiresAt());
        assertNotNull(decodedJwt.getIssuedAt());
        assertTrue(decodedJwt.getExpiresAt().isAfter(decodedJwt.getIssuedAt()));
    }
}
