package com.hitesh.payledger.auth.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import java.io.IOException;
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
            String pem = new String(
                    publicKeyResource.getInputStream().readAllBytes()
            );

            String base64Key = pem
                    .replace("-----BEGIN PUBLIC KEY-----", "")
                    .replace("-----END PUBLIC KEY-----", "")
                    .replaceAll("\\s", "");

            byte[] keyBytes = Base64.getDecoder().decode(base64Key);

            X509EncodedKeySpec keySpec = new X509EncodedKeySpec(keyBytes);

            KeyFactory keyFactory = KeyFactory.getInstance("RSA");

            RSAPublicKey publicKey =
                    (RSAPublicKey) keyFactory.generatePublic(keySpec);

            NimbusJwtDecoder decoder =
                    NimbusJwtDecoder.withPublicKey(publicKey).build();

            decoder.setJwtValidator(
                    JwtValidators.createDefaultWithIssuer(issuer)
            );

            return decoder;

        } catch (IOException | java.security.GeneralSecurityException exception) {
            throw new IllegalStateException(
                    "Could not load RSA public key",
                    exception
            );
        }
    }
}