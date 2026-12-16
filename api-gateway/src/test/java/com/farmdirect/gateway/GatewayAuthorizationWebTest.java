package com.farmdirect.gateway;

import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockJwt;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.WebFluxTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@WebFluxTest(controllers = GatewayAuthorizationWebTest.ProbeController.class)
@Import({SecurityConfig.class, GatewayAuthorizationWebTest.ProbeController.class})
class GatewayAuthorizationWebTest {

    @Autowired
    private WebTestClient client;

    @DynamicPropertySource
    static void jwtProperties(DynamicPropertyRegistry registry) {
        String testKey = java.util.Base64.getEncoder().encodeToString(
                "farmdirect-test-key-with-at-least-32-bytes".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        registry.add("farmdirect.jwt.secret", () -> testKey);
    }

    @Test
    void diagnosticEndpointRequiresAuthentication() {
        client.get().uri("/products/farmers/7/eligibility")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    void onlyAdminCanAccessDiagnosticEndpoint() {
        client.mutateWith(mockJwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                .get().uri("/products/farmers/7/eligibility")
                .exchange()
                .expectStatus().isEqualTo(HttpStatus.OK);

        client.mutateWith(mockJwt().authorities(new SimpleGrantedAuthority("ROLE_FARMER")))
                .get().uri("/products/farmers/7/eligibility")
                .exchange()
                .expectStatus().isForbidden();

        client.mutateWith(mockJwt().authorities(new SimpleGrantedAuthority("ROLE_CONSUMER")))
                .get().uri("/products/farmers/7/eligibility")
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    void publicCatalogueRemainsPublic() {
        client.get().uri("/products")
                .exchange()
                .expectStatus().isOk();
    }

    @RestController
    public static class ProbeController {
        @GetMapping("/products")
        public String products() {
            return "catalogue";
        }

        @GetMapping("/products/farmers/{farmerId}/eligibility")
        public String eligibility(@PathVariable Long farmerId) {
            return "diagnostic";
        }
    }
}
