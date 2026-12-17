package com.starplatform.modules.portal.controller;

import com.starplatform.common.response.ApiResponse;
import com.starplatform.modules.portal.service.ParentAccountProvisioningService;
import com.starplatform.modules.portal.service.ParentAccountProvisioningService.LinkParentRequest;
import com.starplatform.modules.portal.service.ParentAccountProvisioningService.LinkedParentDto;
import com.starplatform.security.StarPrincipal;
import com.starplatform.security.TenantGuard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * School Admin endpoints for provisioning and linking PARENT accounts to students
 * strictly within the authenticated school.
 */
@RestController
@RequestMapping("/api/v1/students/{studentId}/parents")
@Tag(name = "Parent Account Provisioning", description = "School Admin parent login provisioning and student linking")
public class ParentLinkAdminController {

    private final ParentAccountProvisioningService provisioningService;

    public ParentLinkAdminController(ParentAccountProvisioningService provisioningService) {
        this.provisioningService = provisioningService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('student.read')")
    @Operation(summary = "List active parent/guardian accounts linked to a student")
    public ResponseEntity<ApiResponse<List<LinkedParentDto>>> listLinkedParents(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID studentId
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok(
                "Linked parents retrieved",
                provisioningService.listLinkedParents(institutionId, studentId)
        ));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('student.create')")
    @Operation(summary = "Create or link a PARENT portal login account to a student in the active school")
    public ResponseEntity<ApiResponse<LinkedParentDto>> linkParent(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID studentId,
            @Valid @RequestBody LinkParentRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        LinkedParentDto result = provisioningService.provisionOrLinkParent(
                institutionId, studentId, request, principal.userId());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Parent account linked successfully", result));
    }

    @DeleteMapping("/{linkId}")
    @PreAuthorize("hasAuthority('student.create')")
    @Operation(summary = "Unlink a parent account from a student")
    public ResponseEntity<ApiResponse<Void>> unlinkParent(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID studentId,
            @PathVariable UUID linkId
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        provisioningService.unlinkParent(institutionId, studentId, linkId, principal.userId());
        return ResponseEntity.ok(ApiResponse.ok("Parent link removed"));
    }
}
