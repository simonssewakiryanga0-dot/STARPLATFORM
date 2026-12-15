package com.starplatform.modules.portal.controller;

import com.starplatform.common.response.ApiResponse;
import com.starplatform.modules.portal.dto.PortalAccountDtos.PortalAccountCredentialsDto;
import com.starplatform.modules.portal.dto.PortalAccountDtos.PortalAccountStatusDto;
import com.starplatform.modules.portal.dto.PortalAccountDtos.ProvisionPortalAccountRequest;
import com.starplatform.modules.portal.dto.PortalAccountDtos.ResetPortalPasswordRequest;
import com.starplatform.modules.portal.dto.PortalAccountDtos.UpdatePortalAccountStatusRequest;
import com.starplatform.modules.portal.service.PortalAccountProvisioningService;
import com.starplatform.security.StarPrincipal;
import com.starplatform.security.TenantGuard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * School Admin endpoints for provisioning, resetting passwords, and suspending/activating
 * Teacher and Student portal login accounts within the active school.
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Portal Account Provisioning", description = "School Admin management of Teacher and Student portal login accounts")
public class PortalAccountController {

    private final PortalAccountProvisioningService provisioningService;

    public PortalAccountController(PortalAccountProvisioningService provisioningService) {
        this.provisioningService = provisioningService;
    }

    // ==================== TEACHER ACCOUNTS ====================

    @GetMapping("/teachers/{id}/portal-account")
    @PreAuthorize("hasAuthority('teacher.read')")
    @Operation(summary = "View portal login account status for a teacher in the active school")
    public ResponseEntity<ApiResponse<PortalAccountStatusDto>> getTeacherPortalAccount(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok(
                "Teacher portal account status retrieved",
                provisioningService.getTeacherPortalAccount(institutionId, id)
        ));
    }

    @PostMapping("/teachers/{id}/portal-account")
    @PreAuthorize("hasAuthority('teacher.create')")
    @Operation(summary = "Provision a portal login account for a teacher (auto-generates strong password if omitted)")
    public ResponseEntity<ApiResponse<PortalAccountCredentialsDto>> provisionTeacherPortalAccount(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) ProvisionPortalAccountRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        PortalAccountCredentialsDto created = provisioningService.provisionTeacherPortalAccount(
                institutionId, id, request, principal.userId());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Teacher portal account provisioned successfully", created));
    }

    @PostMapping("/teachers/{id}/portal-account/reset-password")
    @PreAuthorize("hasAuthority('teacher.create')")
    @Operation(summary = "Reset a teacher's portal password and revoke active sessions")
    public ResponseEntity<ApiResponse<PortalAccountCredentialsDto>> resetTeacherPortalPassword(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) ResetPortalPasswordRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        PortalAccountCredentialsDto creds = provisioningService.resetTeacherPortalPassword(
                institutionId, id, request, principal.userId());
        return ResponseEntity.ok(ApiResponse.ok("Teacher portal password reset successfully", creds));
    }

    @PatchMapping("/teachers/{id}/portal-account/status")
    @PreAuthorize("hasAuthority('teacher.create')")
    @Operation(summary = "Suspend or reactivate a teacher's portal access (ACTIVE or SUSPENDED)")
    public ResponseEntity<ApiResponse<PortalAccountStatusDto>> updateTeacherPortalAccountStatus(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody UpdatePortalAccountStatusRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        PortalAccountStatusDto updated = provisioningService.updateTeacherPortalAccountStatus(
                institutionId, id, request, principal.userId());
        return ResponseEntity.ok(ApiResponse.ok("Teacher portal access status updated", updated));
    }

    // ==================== STUDENT ACCOUNTS ====================

    @GetMapping("/students/{id}/portal-account")
    @PreAuthorize("hasAuthority('student.read')")
    @Operation(summary = "View portal login account status for a student in the active school")
    public ResponseEntity<ApiResponse<PortalAccountStatusDto>> getStudentPortalAccount(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok(
                "Student portal account status retrieved",
                provisioningService.getStudentPortalAccount(institutionId, id)
        ));
    }

    @PostMapping("/students/{id}/portal-account")
    @PreAuthorize("hasAuthority('student.update')")
    @Operation(summary = "Provision a portal login account for a student (auto-generates strong password if omitted)")
    public ResponseEntity<ApiResponse<PortalAccountCredentialsDto>> provisionStudentPortalAccount(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) ProvisionPortalAccountRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        PortalAccountCredentialsDto created = provisioningService.provisionStudentPortalAccount(
                institutionId, id, request, principal.userId());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Student portal account provisioned successfully", created));
    }

    @PostMapping("/students/{id}/portal-account/reset-password")
    @PreAuthorize("hasAuthority('student.update')")
    @Operation(summary = "Reset a student's portal password and revoke active sessions")
    public ResponseEntity<ApiResponse<PortalAccountCredentialsDto>> resetStudentPortalPassword(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) ResetPortalPasswordRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        PortalAccountCredentialsDto creds = provisioningService.resetStudentPortalPassword(
                institutionId, id, request, principal.userId());
        return ResponseEntity.ok(ApiResponse.ok("Student portal password reset successfully", creds));
    }

    @PatchMapping("/students/{id}/portal-account/status")
    @PreAuthorize("hasAuthority('student.update')")
    @Operation(summary = "Suspend or reactivate a student's portal access (ACTIVE or SUSPENDED)")
    public ResponseEntity<ApiResponse<PortalAccountStatusDto>> updateStudentPortalAccountStatus(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody UpdatePortalAccountStatusRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        PortalAccountStatusDto updated = provisioningService.updateStudentPortalAccountStatus(
                institutionId, id, request, principal.userId());
        return ResponseEntity.ok(ApiResponse.ok("Student portal access status updated", updated));
    }
}
