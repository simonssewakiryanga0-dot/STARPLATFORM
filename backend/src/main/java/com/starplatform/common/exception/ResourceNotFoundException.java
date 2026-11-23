package com.starplatform.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown when a requested entity does not exist or is outside the caller's authorized tenant.
 */
public class ResourceNotFoundException extends StarPlatformException {

    public ResourceNotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", message);
    }

    public ResourceNotFoundException(String errorCode, String message) {
        super(HttpStatus.NOT_FOUND, errorCode, message);
    }
}
