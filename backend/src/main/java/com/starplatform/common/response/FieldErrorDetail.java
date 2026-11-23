package com.starplatform.common.response;

/**
 * Represents a single field-level validation error returned in API error responses.
 */
public record FieldErrorDetail(
        String field,
        String message
) {
}
