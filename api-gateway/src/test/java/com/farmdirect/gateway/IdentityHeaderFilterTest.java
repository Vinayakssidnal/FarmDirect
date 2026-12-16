package com.farmdirect.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.reactive.function.server.MockServerRequest;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;

class IdentityHeaderFilterTest {
    private static final String INTERNAL_KEY = "trusted-internal-service-key-0123456789";

    @Test
    void stripsSpoofedIdentityAndInternalHeadersFromUnauthenticatedRequest() {
        IdentityHeaderFilter filter = new IdentityHeaderFilter(INTERNAL_KEY);
        var request = MockServerHttpRequest.get("/products")
                .header("X-FarmDirect-Role", "ADMIN")
                .header("X-FarmDirect-Profile-Id", "1")
                .header("X-FarmDirect-User", "attacker@example.test")
                .header("X-FarmDirect-Diagnostic-Id", "spoofed-diagnostic-id")
                .header("X-FarmDirect-Internal-Key", "spoofed")
                .build();
        var exchange = MockServerWebExchange.from(request);
        AtomicReference<org.springframework.web.server.ServerWebExchange> forwarded = new AtomicReference<>();

        filter.filter(exchange, next -> {
            forwarded.set(next);
            return Mono.empty();
        }).block();

        assertThat(forwarded.get().getRequest().getHeaders()).doesNotContainKeys(
                "X-FarmDirect-Role", "X-FarmDirect-Profile-Id", "X-FarmDirect-User",
                "X-FarmDirect-Diagnostic-Id");
        assertThat(forwarded.get().getRequest().getHeaders().getFirst("X-FarmDirect-Internal-Key"))
                .isEqualTo(INTERNAL_KEY);
    }

    @Test
    void injectsIdentityOnlyFromValidatedJwt() {
        IdentityHeaderFilter filter = new IdentityHeaderFilter(INTERNAL_KEY);
        Jwt jwt = Jwt.withTokenValue("signed").header("alg", "HS256")
                .claim("sub", "buyer@example.test").claim("role", "CONSUMER").claim("profileId", 42L).build();
        JwtAuthenticationToken authentication = new JwtAuthenticationToken(jwt);
        var request = MockServerHttpRequest.get("/orders")
                .header("X-FarmDirect-Role", "ADMIN")
                .build();
        var exchange = MockServerWebExchange.from(request).mutate()
                .principal(Mono.just(authentication)).build();
        AtomicReference<org.springframework.web.server.ServerWebExchange> forwarded = new AtomicReference<>();

        filter.filter(exchange, next -> {
            forwarded.set(next);
            return Mono.empty();
        }).block();

        var headers = forwarded.get().getRequest().getHeaders();
        assertThat(headers.getFirst("X-FarmDirect-Role")).isEqualTo("CONSUMER");
        assertThat(headers.getFirst("X-FarmDirect-Profile-Id")).isEqualTo("42");
        assertThat(headers.getFirst("X-FarmDirect-User")).isEqualTo("buyer@example.test");
        assertThat(headers.getFirst("X-FarmDirect-Internal-Key")).isEqualTo(INTERNAL_KEY);
    }
}
