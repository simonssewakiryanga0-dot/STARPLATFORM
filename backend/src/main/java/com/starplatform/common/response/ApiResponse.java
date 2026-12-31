package com.starplatform.common.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.slf4j.MDC;

import java.time.Instant;
import java.util.List;

/**
 * Standard JSON response envelope defined in STAR-API-001 (Sections 27 & 28).
 * Every REST endpoint returns this consistent structure so Web, Desktop, and Mobile
 * clients can handle successes and errors uniformly.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(
        boolean success,
        String message,
        T data,
        String errorCode,
        List<FieldErrorDetail> errors,
        Instant timestamp,
        String requestId
) {

    public static final String REQUEST_ID_MDC_KEY = "requestId";

    public static <T> ApiResponse<T> ok(String message, T data) {
        return new ApiResponse<>(
                true,
                message,
                data,
                null,
                null,
                Instant.now(),
                MDC.get(REQUEST_ID_MDC_KEY)
        );
    }

    public static <T> ApiResponse<T> ok(String message) {
        return ok(message, null);
    }

    public static ApiResponse<Void> error(String message, String errorCode) {
        return new ApiResponse<>(
                false,
                message,
                null,
                errorCode,
                null,
                Instant.now(),
                MDC.get(REQUEST_ID_MDC_KEY)
        );
    }

    public static ApiResponse<Void> error(String message, String errorCode, List<FieldErrorDetail> errors) {
        return new ApiResponse<>(
                false,
                message,
                null,
                errorCode,
                errors,
                Instant.now(),
                MDC.get(REQUEST_ID_MDC_KEY)
        );
    }

    public static <T> ApiResponse<T> errorWithData(String message, String errorCode, T data) {
        return new ApiResponse<>(
                false,
                message,
                data,
                errorCode,
                null,
                Instant.now(),
                MDC.get(REQUEST_ID_MDC_KEY)
        );
    }
}
