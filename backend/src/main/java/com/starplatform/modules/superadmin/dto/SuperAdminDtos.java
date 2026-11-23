package com.starplatform.modules.superadmin.dto;

import com.starplatform.modules.audit.dto.AuditLogDto;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.entity.InstitutionPhoto;
import com.starplatform.modules.subscriptions.dto.SubscriptionDtos.SubscriptionDto;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class SuperAdminDtos {

    private SuperAdminDtos() {
    }

    public record DashboardSummaryDto(
            long totalInstitutions,
            long activeInstitutions,
            long suspendedInstitutions,
            long totalUsers,
            long activeSubscriptions,
            long todayAuditActivities,
            long criticalAuditEvents,
            List<AuditLogDto> recentActivities
    ) {
    }

    public record RegisterInstitutionRequest(
            @NotBlank(message = "Institution code is required")
            @Size(min = 2, max = 50)
            String institutionCode,

            @NotBlank(message = "School/institution name is required")
            @Size(max = 255)
            String institutionName,

            @NotNull(message = "Institution type is required")
            Institution.InstitutionType institutionType,

            @Size(max = 100)
            String registrationNumber,

            @Size(max = 255)
            String motto,

            String description,

            @NotBlank(message = "Official email is required")
            @Email(message = "Invalid email format")
            String email,

            @Size(max = 30)
            String phoneNumber,

            @Size(max = 255)
            String website,

            String physicalAddress,

            @Size(max = 100)
            String district,

            @Size(min = 2, max = 2)
            String countryCode,

            // Optional initial School Admin account (matches Add New School mockup)
            String adminFirstName,
            String adminLastName,
            @Email(message = "Invalid administrator email")
            String adminEmail,
            String adminPhone,
            @Size(min = 8, max = 128, message = "Administrator password must be at least 8 characters")
            String adminPassword,

            // Optional initial subscription package
            String subscriptionPlanCode,
            @Min(1)
            Integer subscriptionDurationDays
    ) {
    }

    public record UpdateInstitutionRequest(
            @Size(max = 255) String institutionName,
            Institution.InstitutionType institutionType,
            @Size(max = 100) String registrationNumber,
            @Size(max = 255) String motto,
            String description,
            @Email String email,
            @Size(max = 30) String phoneNumber,
            @Size(max = 255) String website,
            String physicalAddress,
            @Size(max = 100) String district,
            @Size(min = 2, max = 2) String countryCode
    ) {
    }

    public record StatusChangeReasonRequest(
            @Size(max = 500) String reason
    ) {
    }

    public record InstitutionPhotoDto(
            UUID id,
            String photoKey,
            String caption,
            int displayOrder,
            Instant createdAt
    ) {
        public static InstitutionPhotoDto from(InstitutionPhoto photo) {
            return new InstitutionPhotoDto(
                    photo.getId(),
                    photo.getPhotoKey(),
                    photo.getCaption(),
                    photo.getDisplayOrder(),
                    photo.getCreatedAt()
            );
        }
    }

    public record InstitutionDetailDto(
            UUID id,
            String institutionCode,
            String institutionName,
            String institutionType,
            String registrationNumber,
            String motto,
            String description,
            String email,
            String phoneNumber,
            String website,
            String physicalAddress,
            String district,
            String countryCode,
            String logoKey,
            String status,
            long memberCount,
            List<InstitutionPhotoDto> photos,
            SubscriptionDto subscription,
            Instant createdAt,
            Instant updatedAt
    ) {
    }
}
