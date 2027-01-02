package com.hitesh.payledger.account.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

@Configuration
public class JwtDecoderConfig {

    @Bean
    public JwtDecoder jwtDecoder(
            @Value("${app.jwt.public-key-location}") Resource publicKeyResource,
            @Value("${app.jwt.issuer}") String issuer
    ) {

        try {
            String publicKeyContent = new String(
                    publicKeyResource.getInputStream().readAllBytes(),
                    StandardCharsets.UTF_8
            );

            String publicKeyPem = publicKeyContent
                    .replace("-----BEGIN PUBLIC KEY-----", "")
                    .replace("-----END PUBLIC KEY-----", "")
                    .replaceAll("\\s", "");

            byte[] publicKeyBytes = Base64.getDecoder().decode(publicKeyPem);

            X509EncodedKeySpec keySpec =
                    new X509EncodedKeySpec(publicKeyBytes);

            RSAPublicKey publicKey = (RSAPublicKey) KeyFactory
                    .getInstance("RSA")
                    .generatePublic(keySpec);

            NimbusJwtDecoder decoder = NimbusJwtDecoder
                    .withPublicKey(publicKey)
                    .build();

            decoder.setJwtValidator(
                    JwtValidators.createDefaultWithIssuer(issuer)
            );

            return decoder;

        } catch (IOException | GeneralSecurityException exception) {
            throw new IllegalStateException(
                    "Failed to load RSA public key for JWT verification",
                    exception
            );
        }
    }
}