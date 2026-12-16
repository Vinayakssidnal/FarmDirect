package com.farmdirect.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;

class SecurityConfigTest {

    private static final byte[] SECRET = "farmdirect-test-key-with-at-least-32-bytes".getBytes(StandardCharsets.UTF_8);
    private ReactiveJwtDecoder decoder;

    @BeforeEach
    void setUp() {
        decoder = new SecurityConfig().jwtDecoder(Base64.getEncoder().encodeToString(SECRET));
    }

    @Test
    void acceptsValidHs256TokensAndExposesTheAdminRole() {
        String token = token(SECRET, System.currentTimeMillis() / 1000 + 60);

        assertThat(decoder.decode(token).block().getClaimAsString("role")).isEqualTo("ADMIN");
    }

    @Test
    void rejectsTokensSignedWithAnotherKey() {
        byte[] otherKey = "another-test-key-with-at-least-32-bytes".getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> decoder.decode(token(otherKey, System.currentTimeMillis() / 1000 + 60)).block())
                .isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsExpiredTokens() {
        String token = token(SECRET, System.currentTimeMillis() / 1000 - 60);

        assertThatThrownBy(() -> decoder.decode(token).block()).isInstanceOf(JwtException.class);
    }

    private static String token(byte[] key, long expiresAt) {
        String header = base64Url("{\"alg\":\"HS256\",\"typ\":\"JWT\"}");
        String payload = base64Url("{\"sub\":\"admin@example.invalid\",\"role\":\"ADMIN\",\"exp\":" + expiresAt + "}");
        String signingInput = header + "." + payload;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            String signature = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mac.doFinal(signingInput.getBytes(StandardCharsets.US_ASCII)));
            return signingInput + "." + signature;
        } catch (java.security.GeneralSecurityException exception) {
            throw new IllegalStateException("Could not sign test JWT", exception);
        }
    }

    private static String base64Url(String value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
}
