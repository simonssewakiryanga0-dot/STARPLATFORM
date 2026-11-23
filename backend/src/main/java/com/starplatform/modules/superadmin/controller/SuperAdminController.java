package com.starplatform.modules.superadmin.controller;

import com.starplatform.common.response.ApiResponse;
import com.starplatform.common.response.PageResponse;
import com.starplatform.modules.audit.dto.AuditLogDto;
import com.starplatform.modules.audit.entity.AuditLog;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.superadmin.dto.SuperAdminDtos.DashboardSummaryDto;
import com.starplatform.modules.superadmin.dto.SuperAdminDtos.InstitutionDetailDto;
import com.starplatform.modules.superadmin.dto.SuperAdminDtos.InstitutionPhotoDto;
import com.starplatform.modules.superadmin.dto.SuperAdminDtos.RegisterInstitutionRequest;
import com.starplatform.modules.superadmin.dto.SuperAdminDtos.StatusChangeReasonRequest;
import com.starplatform.modules.superadmin.dto.SuperAdminDtos.UpdateInstitutionRequest;
import com.starplatform.modules.superadmin.service.SuperAdminService;
import com.starplatform.security.StarPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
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

import java.util.UUID;

/**
 * Super Administrator platform-wide administration endpoints (STAR-API-001 Section 8).
 * Strictly locked down to SUPER_ADMIN role — School Admins, Teachers, and Students are always denied.
 */
@RestController
@RequestMapping("/api/v1/super-admin")
@PreAuthorize("hasRole('SUPER_ADMIN')")
@Tag(name = "Super Administrator", description = "Platform-wide administration, school onboarding, media, and audit logs")
public class SuperAdminController {

    private final SuperAdminService superAdminService;
    private final AuditService auditService;

    public SuperAdminController(SuperAdminService superAdminService, AuditService auditService) {
        this.superAdminService = superAdminService;
        this.auditService = auditService;
    }

    @GetMapping("/dashboard")
    @Operation(summary = "Platform dashboard summary")
    public ResponseEntity<ApiResponse<DashboardSummaryDto>> dashboard() {
        return ResponseEntity.ok(ApiResponse.ok(
                "Super Admin dashboard retrieved",
                superAdminService.getDashboardSummary()
        ));
    }

    @GetMapping("/institutions")
    @Operation(summary = "List and filter all registered institutions")
    public ResponseEntity<ApiResponse<PageResponse<InstitutionDetailDto>>> listInstitutions(
            @RequestParam(required = false) Institution.InstitutionType type,
            @RequestParam(required = false) Institution.InstitutionStatus status,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        return ResponseEntity.ok(ApiResponse.ok(
                "Institutions retrieved",
                superAdminService.listInstitutions(type, status, search, PageRequest.of(Math.max(page, 0), safeSize))
        ));
    }

    @PostMapping("/institutions")
    @Operation(summary = "Register a new school/institution")
    public ResponseEntity<ApiResponse<InstitutionDetailDto>> registerInstitution(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody RegisterInstitutionRequest request
    ) {
        InstitutionDetailDto created = superAdminService.registerInstitution(request, principal.userId());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Institution registered successfully", created));
    }

    @GetMapping("/institutions/{id}/overview")
    @Operation(summary = "View complete overview of a registered institution")
    public ResponseEntity<ApiResponse<InstitutionDetailDto>> getOverview(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Institution overview retrieved",
                superAdminService.getInstitutionOverview(id)
        ));
    }

    @PatchMapping("/institutions/{id}")
    @Operation(summary = "Update institution profile details")
    public ResponseEntity<ApiResponse<InstitutionDetailDto>> updateInstitution(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateInstitutionRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Institution updated successfully",
                superAdminService.updateInstitution(id, request, principal.userId())
        ));
    }

    @PatchMapping("/institutions/{id}/suspend")
    @Operation(summary = "Suspend an institution")
    public ResponseEntity<ApiResponse<InstitutionDetailDto>> suspendInstitution(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id,
            @RequestBody(required = false) StatusChangeReasonRequest request
    ) {
        String reason = request != null ? request.reason() : null;
        return ResponseEntity.ok(ApiResponse.ok(
                "Institution suspended",
                superAdminService.changeInstitutionStatus(id, Institution.InstitutionStatus.SUSPENDED, reason, principal.userId())
        ));
    }

    @PatchMapping("/institutions/{id}/activate")
    @Operation(summary = "Activate an institution")
    public ResponseEntity<ApiResponse<InstitutionDetailDto>> activateInstitution(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id,
            @RequestBody(required = false) StatusChangeReasonRequest request
    ) {
        String reason = request != null ? request.reason() : null;
        return ResponseEntity.ok(ApiResponse.ok(
                "Institution activated",
                superAdminService.changeInstitutionStatus(id, Institution.InstitutionStatus.ACTIVE, reason, principal.userId())
        ));
    }

    @PostMapping(value = "/institutions/{id}/logo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Upload original school logo (PNG, JPEG, or WebP)")
    public ResponseEntity<ApiResponse<InstitutionDetailDto>> uploadLogo(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id,
            @RequestParam("file") MultipartFile file
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "School logo uploaded successfully",
                superAdminService.uploadInstitutionLogo(id, file, principal.userId())
        ));
    }

    @PostMapping(value = "/institutions/{id}/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Upload school building/gallery photo (max 5 per school)")
    public ResponseEntity<ApiResponse<InstitutionPhotoDto>> uploadPhoto(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id,
            @RequestParam("file") MultipartFile file,
            @RequestParam(required = false) String caption
    ) {
        InstitutionPhotoDto photo = superAdminService.uploadInstitutionPhoto(id, file, caption, principal.userId());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("School photograph uploaded successfully", photo));
    }

    @DeleteMapping("/institutions/{id}/photos/{photoId}")
    @Operation(summary = "Delete a school gallery photograph")
    public ResponseEntity<ApiResponse<Void>> deletePhoto(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id,
            @PathVariable UUID photoId
    ) {
        superAdminService.deleteInstitutionPhoto(id, photoId, principal.userId());
        return ResponseEntity.ok(ApiResponse.ok("School photograph removed"));
    }

    @GetMapping("/audit-logs")
    @Operation(summary = "Search and filter platform audit logs")
    public ResponseEntity<ApiResponse<PageResponse<AuditLogDto>>> auditLogs(
            @RequestParam(required = false) UUID institutionId,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) AuditLog.AuditLevel level,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        return ResponseEntity.ok(ApiResponse.ok(
                "Audit logs retrieved",
                auditService.searchLogs(institutionId, action, level, search, PageRequest.of(Math.max(page, 0), safeSize))
        ));
    }
}
