package com.starplatform.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown when a request conflicts with an existing unique record
 * (e.g., duplicate admission number, staff ID, or institution code).
 */
public class ConflictException extends StarPlatformException {

    public ConflictException(String errorCode, String message) {
        super(HttpStatus.CONFLICT, errorCode, message);
    }

    public ConflictException(String message) {
        super(HttpStatus.CONFLICT, "RESOURCE_CONFLICT", message);
    }
}
