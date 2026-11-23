package com.starplatform.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown when input is syntactically valid JSON but violates a STAR PLATFORM business rule
 * (e.g., marks exceed maximum score, invalid academic hierarchy, expired exam window).
 */
public class BusinessValidationException extends StarPlatformException {

    public BusinessValidationException(String errorCode, String message) {
        super(HttpStatus.UNPROCESSABLE_ENTITY, errorCode, message);
    }

    public BusinessValidationException(String message) {
        super(HttpStatus.UNPROCESSABLE_ENTITY, "BUSINESS_VALIDATION_ERROR", message);
    }
}
