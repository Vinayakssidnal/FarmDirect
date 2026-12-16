package com.farmdirect.common.exception;

import org.springframework.http.HttpStatus;

/** A business rule was violated (insufficient stock, invalid status change, unverified farmer...). */
public class BusinessException extends RuntimeException {

    private final HttpStatus status;

    public BusinessException(String message) {
        this(message, HttpStatus.CONFLICT);
    }

    public BusinessException(String message, HttpStatus status) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
