package com.farmdirect.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import feign.RequestTemplate;

class InternalServiceRequestFilterTest {
    private static final String INTERNAL_KEY = "trusted-internal-service-key-0123456789";

    @Test
    void rejectsRequestsWithoutTheSharedKey() throws Exception {
        InternalServiceRequestFilter filter = new InternalServiceRequestFilter(INTERNAL_KEY);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(new MockHttpServletRequest("GET", "/orders"), response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(401);
    }

    @Test
    void allowsRequestsWithTheSharedKey() throws Exception {
        InternalServiceRequestFilter filter = new InternalServiceRequestFilter(INTERNAL_KEY);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/orders");
        request.addHeader(InternalServiceHeaders.KEY, INTERNAL_KEY);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void healthProbeDoesNotRequireTheSharedKey() throws Exception {
        InternalServiceRequestFilter filter = new InternalServiceRequestFilter(INTERNAL_KEY);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(new MockHttpServletRequest("GET", "/actuator/health"), response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void feignRequestsCarryTheSharedKey() {
        RequestTemplate template = new RequestTemplate();
        new InternalServiceSecurityConfiguration()
                .internalServiceRequestInterceptor(INTERNAL_KEY).apply(template);

        assertThat(template.headers().get(InternalServiceHeaders.KEY)).containsExactly(INTERNAL_KEY);
    }
}
