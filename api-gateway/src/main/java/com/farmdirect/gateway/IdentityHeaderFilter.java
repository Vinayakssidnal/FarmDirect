package com.farmdirect.gateway;

import org.springframework.http.HttpHeaders;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpRequestDecorator;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import java.util.Optional;

@Component
public class IdentityHeaderFilter implements GlobalFilter, Ordered {
    private final String internalServiceKey;

    public IdentityHeaderFilter(@Value("${farmdirect.internal.service-key:}") String internalServiceKey) {
        this.internalServiceKey = internalServiceKey;
        if (internalServiceKey.getBytes(java.nio.charset.StandardCharsets.UTF_8).length < 32) {
            throw new IllegalArgumentException("INTERNAL_SERVICE_KEY must contain at least 32 UTF-8 bytes");
        }
    }

    @Override public int getOrder() { return -1; }
    @Override public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        return exchange.getPrincipal()
                .map(principal -> principal instanceof JwtAuthenticationToken jwt ? Optional.of(jwt) : Optional.<JwtAuthenticationToken>empty())
                .defaultIfEmpty(Optional.empty())
                .flatMap(identity -> {
                    JwtAuthenticationToken jwt = identity.orElse(null);
                    ServerHttpRequest sanitized = new ServerHttpRequestDecorator(exchange.getRequest()) {
                        @Override public HttpHeaders getHeaders() {
                            HttpHeaders headers = new HttpHeaders();
                            headers.putAll(super.getHeaders());
                            headers.remove("X-FarmDirect-User");
                            headers.remove("X-FarmDirect-Role");
                            headers.remove("X-FarmDirect-Profile-Id");
                            headers.remove("X-FarmDirect-Internal-Key");
                            headers.remove("X-FarmDirect-Diagnostic-Id");
                            if (!internalServiceKey.isBlank()) {
                                headers.set("X-FarmDirect-Internal-Key", internalServiceKey);
                            }
                            if (jwt != null) {
                                headers.set("X-FarmDirect-User", jwt.getToken().getSubject());
                                headers.set("X-FarmDirect-Role", jwt.getToken().getClaimAsString("role"));
                                Object profileId = jwt.getToken().getClaim("profileId");
                                if (profileId != null) headers.set("X-FarmDirect-Profile-Id", profileId.toString());
                            }
                            return HttpHeaders.readOnlyHttpHeaders(headers);
                        }
                    };
                    return chain.filter(exchange.mutate().request(sanitized).build());
                });
    }
}
