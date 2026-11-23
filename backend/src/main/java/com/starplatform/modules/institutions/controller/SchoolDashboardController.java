package com.starplatform.modules.institutions.controller;

import com.starplatform.common.response.ApiResponse;
import com.starplatform.modules.auth.dto.InstitutionSummaryDto;
import com.starplatform.modules.institutions.dto.SchoolAdminDtos.SchoolDashboardDto;
import com.starplatform.modules.institutions.dto.SchoolAdminDtos.UpdateSchoolBrandingRequest;
import com.starplatform.modules.institutions.dto.SchoolAdminDtos.UpsertSettingRequest;
import com.starplatform.modules.institutions.service.SchoolAdminService;
import com.starplatform.security.StarPrincipal;
import com.starplatform.security.TenantGuard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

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
    @PreAuthorize("hasAuthority('institution.settings.edit')")
    @Operation(summary = "Update own school motto, description, and contact info")
    public ResponseEntity<ApiResponse<InstitutionSummaryDto>> updateBranding(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody UpdateSchoolBrandingRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok(
                "School branding updated",
                schoolAdminService.updateSchoolBranding(institutionId, request, principal.userId())
        ));
    }

    @GetMapping("/institutions/current/settings")
    @Operation(summary = "Get own school settings")
    public ResponseEntity<ApiResponse<Map<String, Map<String, Object>>>> getSettings(
            @AuthenticationPrincipal StarPrincipal principal
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok("School settings retrieved", schoolAdminService.getSettings(institutionId)));
    }

    @PatchMapping("/institutions/current/settings")
    @PreAuthorize("hasAuthority('institution.settings.edit')")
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
}
