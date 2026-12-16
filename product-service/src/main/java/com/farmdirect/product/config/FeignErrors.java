package com.farmdirect.product.config;

import org.springframework.http.HttpStatus;

import com.farmdirect.common.exception.BusinessException;
import com.farmdirect.common.exception.ResourceNotFoundException;
import com.farmdirect.common.exception.ServiceUnavailableException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import feign.FeignException;

public final class FeignErrors {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private FeignErrors() {
    }

    public static RuntimeException translate(String service, Throwable cause) {
        if (cause instanceof FeignException fe && fe.status() >= 400 && fe.status() < 500) {
            String message = extractMessage(fe, service + " rejected the request");
            if (fe.status() == 404) {
                return new ResourceNotFoundException(message);
            }
            return new BusinessException(message, HttpStatus.valueOf(fe.status()));
        }
        return new ServiceUnavailableException(service + " is currently unavailable. Please try again shortly.");
    }

    private static String extractMessage(FeignException fe, String fallback) {
        try {
            JsonNode node = MAPPER.readTree(fe.contentUTF8());
            if (node != null && node.hasNonNull("message")) {
                return node.get("message").asText();
            }
        } catch (Exception ignored) {
            // body was not JSON
        }
        return fallback;
    }
}
