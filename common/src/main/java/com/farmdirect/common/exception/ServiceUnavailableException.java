package com.farmdirect.common.exception;

/** A downstream service could not be reached (circuit open, timeout, connection refused). */
public class ServiceUnavailableException extends RuntimeException {
    public ServiceUnavailableException(String message) {
        super(message);
    }
}
