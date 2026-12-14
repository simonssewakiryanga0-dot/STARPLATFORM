package com.starplatform.modules.portal.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

/**
 * DTOs for School Admin provisioning and lifecycle management of Teacher and Student portal login accounts.
 * Plaintext temporary passwords are ONLY returned once in PortalAccountCredentialsDto and are never persisted or re-read.
 */
public final class PortalAccountDtos {

    private PortalAccountDtos() {
    }

    public record ProvisionPortalAccountRequest(
            @Size(max = 100) String username,
            @Email(message = "Please enter a valid login email address") @Size(max = 255) String email,
            @Size(max = 128) String temporaryPassword,
            @Size(max = 40) String roleName
    ) {
    }

    public record ResetPortalPasswordRequest(
            @Size(max = 128) String temporaryPassword
    ) {
    }

    public record UpdatePortalAccountStatusRequest(
            @NotBlank(message = "Status is required (ACTIVE or SUSPENDED)") String status
    ) {
    }

    public record PortalAccountStatusDto(
            boolean linked,
            UUID userId,
            String username,
            String email,
            String accountStatus,
            String membershipStatus,
            String roleName,
            Instant lastLoginAt
    ) {
        public static PortalAccountStatusDto unlinked() {
            return new PortalAccountStatusDto(false, null, null, null, null, null, null, null);
        }
    }

    public record PortalAccountCredentialsDto(
            UUID userId,
            String username,
            String email,
            String roleName,
            String accountStatus,
            String temporaryPassword,
            boolean generatedPassword
    ) {
    }
}
