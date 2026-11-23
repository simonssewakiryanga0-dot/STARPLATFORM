package com.starplatform.modules.examinations.controller;

import com.starplatform.common.response.ApiResponse;
import com.starplatform.modules.examinations.dto.ExaminationDtos.CreateExaminationRequest;
import com.starplatform.modules.examinations.dto.ExaminationDtos.ExaminationDto;
import com.starplatform.modules.examinations.entity.Examination;
import com.starplatform.modules.examinations.service.ExaminationService;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Physical & online examination management endpoints (STAR-API-001 Section 13).
 */
@RestController
@RequestMapping("/api/v1/examinations")
@Tag(name = "Examination Management", description = "Create, schedule, publish, and cancel examinations")
public class ExaminationController {

    private final ExaminationService examinationService;

    public ExaminationController(ExaminationService examinationService) {
        this.examinationService = examinationService;
    }

    @GetMapping
    @Operation(summary = "List institution examinations")
    public ResponseEntity<ApiResponse<List<ExaminationDto>>> list(@AuthenticationPrincipal StarPrincipal principal) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok("Examinations retrieved", examinationService.listExaminations(institutionId)));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('examination.create')")
    @Operation(summary = "Create and schedule an examination (prevents class time conflicts)")
    public ResponseEntity<ApiResponse<ExaminationDto>> create(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody CreateExaminationRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Examination created", examinationService.createExamination(institutionId, request, principal.userId())));
    }

    @PostMapping("/{id}/publish")
    @PreAuthorize("hasAuthority('examination.create')")
    @Operation(summary = "Publish examination")
    public ResponseEntity<ApiResponse<ExaminationDto>> publish(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok("Examination published", examinationService.changeStatus(institutionId, id, Examination.Status.PUBLISHED, principal.userId())));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('examination.create')")
    @Operation(summary = "Cancel examination")
    public ResponseEntity<ApiResponse<ExaminationDto>> cancel(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok("Examination cancelled", examinationService.changeStatus(institutionId, id, Examination.Status.CANCELLED, principal.userId())));
    }
}
