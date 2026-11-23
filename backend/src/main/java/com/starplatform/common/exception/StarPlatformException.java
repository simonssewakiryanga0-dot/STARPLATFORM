package com.starplatform.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Base runtime exception for predictable STAR PLATFORM domain errors.
 */
public abstract class StarPlatformException extends RuntimeException {

    private final HttpStatus status;
    private final String errorCode;

    protected StarPlatformException(HttpStatus status, String errorCode, String message) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getErrorCode() {
        return errorCode;
    }
}
