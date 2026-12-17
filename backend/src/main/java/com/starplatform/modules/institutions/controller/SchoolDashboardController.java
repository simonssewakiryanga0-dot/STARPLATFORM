package com.starplatform.modules.institutions.controller;

import com.starplatform.common.response.ApiResponse;
import com.starplatform.modules.auth.dto.InstitutionSummaryDto;
import com.starplatform.modules.institutions.dto.SchoolAdminDtos.SchoolDashboardDto;
import com.starplatform.modules.institutions.dto.SchoolAdminDtos.UpdateSchoolBrandingRequest;
import com.starplatform.modules.institutions.dto.SchoolAdminDtos.UpsertSettingRequest;
import com.starplatform.modules.institutions.service.SchoolAdminService;
import com.starplatform.modules.superadmin.dto.SuperAdminDtos.InstitutionPhotoDto;
import com.starplatform.security.StarPrincipal;
import com.starplatform.security.TenantGuard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;
import java.util.UUID;

/**
 * Own-school dashboard and settings endpoints for School Administrators.
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "School Administration", description = "Own-school dashboard, branding, and settings")
public class SchoolDashboardController {

    private final SchoolAdminService schoolAdminService;

    public SchoolDashboardController(SchoolAdminService schoolAdminService) {
        this.schoolAdminService = schoolAdminService;
    }

    @GetMapping("/school/dashboard")
    @Operation(summary = "Get own-school dashboard metrics and branding (strictly tenant-isolated)")
    public ResponseEntity<ApiResponse<SchoolDashboardDto>> getDashboard(@AuthenticationPrincipal StarPrincipal principal) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok(
                "School dashboard retrieved",
                schoolAdminService.getSchoolDashboard(institutionId)
        ));
    }

    @PatchMapping("/institutions/current/branding")
    @PreAuthorize("hasRole('SCHOOL_ADMIN') and hasAuthority('institution.settings.edit')")
    @Operation(summary = "Update own school profile, contact details, and branding colors")
    public ResponseEntity<ApiResponse<InstitutionSummaryDto>> updateBranding(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody UpdateSchoolBrandingRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok(
                "School identity and branding updated",
                schoolAdminService.updateSchoolBranding(institutionId, request, principal.userId())
        ));
    }

    @GetMapping("/institutions/current/settings")
    @PreAuthorize("hasRole('SCHOOL_ADMIN')")
    @Operation(summary = "Get own school settings")
    public ResponseEntity<ApiResponse<Map<String, Map<String, Object>>>> getSettings(
            @AuthenticationPrincipal StarPrincipal principal
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok("School settings retrieved", schoolAdminService.getSettings(institutionId)));
    }

    @PatchMapping("/institutions/current/settings")
    @PreAuthorize("hasRole('SCHOOL_ADMIN') and hasAuthority('institution.settings.edit')")
    @Operation(summary = "Update an own-school setting key")
    public ResponseEntity<ApiResponse<Map<String, Map<String, Object>>>> upsertSetting(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody UpsertSettingRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok(
                "School setting saved",
                schoolAdminService.upsertSetting(institutionId, request, principal.userId())
        ));
    }

    @PostMapping(value = "/institutions/current/logo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('SCHOOL_ADMIN') and hasAuthority('institution.settings.edit')")
    @Operation(summary = "Upload or replace own school logo (PNG, JPEG, WebP up to 5 MB)")
    public ResponseEntity<ApiResponse<InstitutionSummaryDto>> uploadOwnLogo(
            @AuthenticationPrincipal StarPrincipal principal,
            @RequestParam("file") MultipartFile file
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok(
                "School logo uploaded successfully",
                schoolAdminService.uploadOwnLogo(institutionId, file, principal.userId())
        ));
    }

    @DeleteMapping("/institutions/current/logo")
    @PreAuthorize("hasRole('SCHOOL_ADMIN') and hasAuthority('institution.settings.edit')")
    @Operation(summary = "Remove own school logo")
    public ResponseEntity<ApiResponse<InstitutionSummaryDto>> deleteOwnLogo(
            @AuthenticationPrincipal StarPrincipal principal
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok(
                "School logo removed successfully",
                schoolAdminService.deleteOwnLogo(institutionId, principal.userId())
        ));
    }

    @PostMapping(value = "/institutions/current/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('SCHOOL_ADMIN') and hasAuthority('institution.settings.edit')")
    @Operation(summary = "Upload own school gallery photo (PNG, JPEG, WebP up to 5 MB; max 5 photos)")
    public ResponseEntity<ApiResponse<InstitutionPhotoDto>> uploadOwnPhoto(
            @AuthenticationPrincipal StarPrincipal principal,
            @RequestParam("file") MultipartFile file,
            @RequestParam(required = false) String caption
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(
                        "School photograph uploaded successfully",
                        schoolAdminService.uploadOwnPhoto(institutionId, file, caption, principal.userId())
                ));
    }

    @DeleteMapping("/institutions/current/photos/{photoId}")
    @PreAuthorize("hasRole('SCHOOL_ADMIN') and hasAuthority('institution.settings.edit')")
    @Operation(summary = "Delete an own school gallery photograph")
    public ResponseEntity<ApiResponse<Void>> deleteOwnPhoto(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID photoId
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        schoolAdminService.deleteOwnPhoto(institutionId, photoId, principal.userId());
        return ResponseEntity.ok(ApiResponse.ok("School photograph removed"));
    }
}
