package com.farmdirect.common.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

public class InternalServiceRequestFilter extends OncePerRequestFilter {
    private final byte[] expectedKey;

    public InternalServiceRequestFilter(@Value("${INTERNAL_SERVICE_KEY:}") String key) {
        this.expectedKey = key.getBytes(StandardCharsets.UTF_8);
        if (expectedKey.length < 32) {
            throw new IllegalArgumentException("INTERNAL_SERVICE_KEY must contain at least 32 UTF-8 bytes");
        }
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return request.getRequestURI().equals("/actuator/health")
                || request.getRequestURI().startsWith("/actuator/health/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String supplied = request.getHeader(InternalServiceHeaders.KEY);
        if (expectedKey.length == 0 || supplied == null
                || !MessageDigest.isEqual(expectedKey, supplied.getBytes(StandardCharsets.UTF_8))) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Trusted service request required");
            return;
        }
        chain.doFilter(request, response);
    }
}
