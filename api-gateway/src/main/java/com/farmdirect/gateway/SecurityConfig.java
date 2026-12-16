package com.farmdirect.gateway;

import java.util.Base64;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverterAdapter;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;

@Configuration
public class SecurityConfig {
    @Bean ReactiveJwtDecoder jwtDecoder(@Value("${farmdirect.jwt.secret}") String secret) {
        byte[] bytes = Base64.getDecoder().decode(secret);
        if (bytes.length < 32) throw new IllegalArgumentException("JWT_SECRET must decode to at least 32 bytes");
        SecretKey key = new SecretKeySpec(bytes, "HmacSHA256");
        return NimbusReactiveJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
    }
    @Bean SecurityWebFilterChain security(ServerHttpSecurity http) {
        var converter = new ReactiveJwtAuthenticationConverterAdapter(jwt -> {
            String role = jwt.getClaimAsString("role");
            var authorities = role == null ? List.<org.springframework.security.core.authority.SimpleGrantedAuthority>of() :
                    List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_" + role));
            return new JwtAuthenticationToken(jwt, authorities, jwt.getSubject());
        });
        return http.csrf(ServerHttpSecurity.CsrfSpec::disable)
                .authorizeExchange(auth -> auth
                        .pathMatchers("/auth/login", "/auth/register", "/actuator/health").permitAll()
                        .pathMatchers("/auth/profile").hasAnyRole("FARMER", "CONSUMER")
                        .pathMatchers(HttpMethod.GET, "/consumers/*/owned-by", "/farmers/*/owned-by").denyAll()
                        .pathMatchers(HttpMethod.GET, "/farmers", "/farmers/**").permitAll()
                        .pathMatchers(HttpMethod.GET, "/products/farmers/*/eligibility").hasRole("ADMIN")
                        .pathMatchers(HttpMethod.GET, "/products", "/products/**").permitAll()
                        .pathMatchers(HttpMethod.POST, "/farmers").hasRole("FARMER")
                        .pathMatchers(HttpMethod.PUT, "/farmers/*/verify").hasRole("ADMIN")
                        .pathMatchers(HttpMethod.PUT, "/farmers/*/rating").denyAll()
                        .pathMatchers(HttpMethod.PUT, "/products/*/release-legacy").denyAll()
                        .pathMatchers("/farmers/**").hasAnyRole("FARMER", "ADMIN")
                        .pathMatchers(HttpMethod.GET, "/consumers").hasRole("ADMIN")
                        .pathMatchers("/consumers/**").hasAnyRole("CONSUMER", "ADMIN")
                        .pathMatchers(HttpMethod.POST, "/products").hasRole("FARMER")
                        .pathMatchers(HttpMethod.PUT, "/products/*/reserve", "/products/*/release").hasRole("ADMIN")
                        .pathMatchers("/products/**").hasAnyRole("FARMER", "ADMIN")
                        .pathMatchers(HttpMethod.POST, "/orders").hasRole("CONSUMER")
                        .pathMatchers(HttpMethod.GET, "/orders/farmer/**").hasRole("FARMER")
                        .pathMatchers(HttpMethod.GET, "/orders/admin").hasRole("ADMIN")
                        .pathMatchers("/orders/**").hasAnyRole("CONSUMER", "FARMER", "ADMIN")
                        .anyExchange().authenticated())
                .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.jwtAuthenticationConverter(converter)))
                .build();
    }
}
