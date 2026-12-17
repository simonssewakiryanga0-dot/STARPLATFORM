package com.starplatform.modules.institutions.dto;

import com.starplatform.modules.auth.dto.InstitutionSummaryDto;
import com.starplatform.modules.students.dto.StudentDtos.StudentDto;
import com.starplatform.modules.superadmin.dto.SuperAdminDtos.InstitutionPhotoDto;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class SchoolAdminDtos {

    private SchoolAdminDtos() {
    }

    /**
     * Strictly own-school dashboard data matching the approved School Admin Dashboard mockup.
     * NEVER exposes platform totals, other schools, or Super Admin personal details.
     */
    public record SchoolDashboardDto(
            InstitutionSummaryDto school,
            List<InstitutionPhotoDto> galleryPhotos,
            long totalStudents,
            long activeStudents,
            long totalTeachers,
            long activeTeachers,
            long totalClasses,
            long totalSubjects,
            List<StudentDto> recentStudents
    ) {
    }

    public record UpdateSchoolBrandingRequest(
            UUID schoolId,
            @Size(max = 255) String institutionName,
            @Size(max = 80) String shortName,
            @Size(max = 255) String motto,
            String description,
            @Email String email,
            @Size(max = 30) String phoneNumber,
            @Size(max = 255) String website,
            String physicalAddress,
            @Size(max = 100) String district,
            @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "Primary color must be a valid hex color (e.g. #0d47a1)")
            String primaryColor,
            @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "Secondary color must be a valid hex color (e.g. #d50000)")
            String secondaryColor,
            @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "Login accent color must be a valid hex color (e.g. #041d4d)")
            String loginAccentColor
    ) {
    }

    public record UpsertSettingRequest(
            @NotBlank @Size(max = 100) String settingKey,
            @NotNull Map<String, Object> settingValue
    ) {
    }
}
