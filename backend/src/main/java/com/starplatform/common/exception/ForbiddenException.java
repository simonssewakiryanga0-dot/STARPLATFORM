package com.starplatform.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown when an authenticated user lacks permission or tries to access another institution's data.
 */
public class ForbiddenException extends StarPlatformException {

    public ForbiddenException(String message) {
        super(HttpStatus.FORBIDDEN, "ACCESS_DENIED", message);
    }
}
