package com.starplatform.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown when authentication credentials or tokens are missing, invalid, or expired.
 */
public class UnauthorizedException extends StarPlatformException {

    public UnauthorizedException(String message) {
        super(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", message);
    }
}
