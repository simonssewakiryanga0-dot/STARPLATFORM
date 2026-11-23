package com.starplatform.modules.institutions.dto;

import com.starplatform.modules.auth.dto.InstitutionSummaryDto;
import com.starplatform.modules.students.dto.StudentDtos.StudentDto;
import com.starplatform.modules.superadmin.dto.SuperAdminDtos.InstitutionPhotoDto;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Map;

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
            @Size(max = 255) String motto,
            String description,
            @Email String email,
            @Size(max = 30) String phoneNumber,
            @Size(max = 255) String website,
            String physicalAddress,
            @Size(max = 100) String district
    ) {
    }

    public record UpsertSettingRequest(
            @NotBlank @Size(max = 100) String settingKey,
            @NotNull Map<String, Object> settingValue
    ) {
    }
}
