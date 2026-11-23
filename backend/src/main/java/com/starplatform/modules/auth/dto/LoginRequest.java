package com.starplatform.modules.auth.dto;

import com.starplatform.modules.auth.entity.UserSession;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Login request matching STAR-API-001 Section 5.2 and the approved Login Screen mockup.
 * Supports logging in with either email OR registration number / username (e.g., "VU-SF-1024").
 */
public record LoginRequest(
        String identifier,
        String email,
        @NotBlank(message = "Password is required")
        @Size(min = 6, max = 128, message = "Password length is invalid")
        String password,
        String institutionCode,
        UserSession.ClientType clientType,
        @Size(max = 150, message = "Device name is too long")
        String deviceName
) {

    public String resolvedIdentifier() {
        if (identifier != null && !identifier.isBlank()) {
            return identifier.trim();
        }
        return email != null ? email.trim() : "";
    }
}
