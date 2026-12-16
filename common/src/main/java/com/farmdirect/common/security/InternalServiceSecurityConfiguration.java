package com.farmdirect.common.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import feign.RequestInterceptor;

@Configuration
public class InternalServiceSecurityConfiguration {
    @Bean
    FilterRegistrationBean<InternalServiceRequestFilter> internalServiceRequestFilter(
            @Value("${INTERNAL_SERVICE_KEY:}") String key) {
        FilterRegistrationBean<InternalServiceRequestFilter> registration = new FilterRegistrationBean<>();
        registration.setFilter(new InternalServiceRequestFilter(key));
        registration.setOrder(Integer.MIN_VALUE);
        return registration;
    }

    @Bean
    RequestInterceptor internalServiceRequestInterceptor(@Value("${INTERNAL_SERVICE_KEY:}") String key) {
        return template -> {
            if (!key.isBlank()) {
                template.header(InternalServiceHeaders.KEY, key);
            }
        };
    }
}
