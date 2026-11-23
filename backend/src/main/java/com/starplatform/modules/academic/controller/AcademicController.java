package com.starplatform.modules.academic.controller;

import com.starplatform.common.response.ApiResponse;
import com.starplatform.modules.academic.dto.AcademicDtos.AcademicPeriodDto;
import com.starplatform.modules.academic.dto.AcademicDtos.AcademicUnitDto;
import com.starplatform.modules.academic.dto.AcademicDtos.AcademicYearDto;
import com.starplatform.modules.academic.dto.AcademicDtos.AssignSubjectToUnitRequest;
import com.starplatform.modules.academic.dto.AcademicDtos.CreateAcademicPeriodRequest;
import com.starplatform.modules.academic.dto.AcademicDtos.CreateAcademicUnitRequest;
import com.starplatform.modules.academic.dto.AcademicDtos.CreateAcademicYearRequest;
import com.starplatform.modules.academic.dto.AcademicDtos.CreateSubjectRequest;
import com.starplatform.modules.academic.dto.AcademicDtos.SubjectDto;
import com.starplatform.modules.academic.dto.AcademicDtos.UnitSubjectDto;
import com.starplatform.modules.academic.dto.AcademicDtos.UpdateAcademicUnitRequest;
import com.starplatform.modules.academic.service.AcademicService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Academic structure endpoints (STAR-API-001 Section 10).
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Academic Management", description = "Academic years, terms/semesters, classes/units, and subjects")
public class AcademicController {

    private final AcademicService academicService;

    public AcademicController(AcademicService academicService) {
        this.academicService = academicService;
    }

    @GetMapping("/academic-years")
    @Operation(summary = "List institution academic years")
    public ResponseEntity<ApiResponse<List<AcademicYearDto>>> listAcademicYears(@AuthenticationPrincipal StarPrincipal principal) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok("Academic years retrieved", academicService.listAcademicYears(institutionId)));
    }

    @PostMapping("/academic-years")
    @PreAuthorize("hasAuthority('academic.manage')")
    @Operation(summary = "Create academic year")
    public ResponseEntity<ApiResponse<AcademicYearDto>> createAcademicYear(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody CreateAcademicYearRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Academic year created", academicService.createAcademicYear(institutionId, request)));
    }

    @GetMapping("/academic-periods")
    @Operation(summary = "List terms or semesters")
    public ResponseEntity<ApiResponse<List<AcademicPeriodDto>>> listAcademicPeriods(
            @AuthenticationPrincipal StarPrincipal principal,
            @RequestParam(required = false) UUID academicYearId
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok(
                "Academic periods retrieved",
                academicService.listAcademicPeriods(institutionId, academicYearId)
        ));
    }

    @PostMapping("/academic-periods")
    @PreAuthorize("hasAuthority('academic.manage')")
    @Operation(summary = "Create term or semester")
    public ResponseEntity<ApiResponse<AcademicPeriodDto>> createAcademicPeriod(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody CreateAcademicPeriodRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Academic period created", academicService.createAcademicPeriod(institutionId, request)));
    }

    @GetMapping("/academic-units")
    @Operation(summary = "List classes, streams, departments, or programmes")
    public ResponseEntity<ApiResponse<List<AcademicUnitDto>>> listAcademicUnits(@AuthenticationPrincipal StarPrincipal principal) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok("Academic units retrieved", academicService.listAcademicUnits(institutionId)));
    }

    @PostMapping("/academic-units")
    @PreAuthorize("hasAuthority('academic.manage')")
    @Operation(summary = "Create class, stream, department, or programme")
    public ResponseEntity<ApiResponse<AcademicUnitDto>> createAcademicUnit(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody CreateAcademicUnitRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Academic unit created", academicService.createAcademicUnit(institutionId, request)));
    }

    @PatchMapping("/academic-units/{id}")
    @PreAuthorize("hasAuthority('academic.manage')")
    @Operation(summary = "Update academic unit")
    public ResponseEntity<ApiResponse<AcademicUnitDto>> updateAcademicUnit(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateAcademicUnitRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok("Academic unit updated", academicService.updateAcademicUnit(institutionId, id, request)));
    }

    @GetMapping("/academic-units/{id}/children")
    @Operation(summary = "List child units under a faculty, department, or class")
    public ResponseEntity<ApiResponse<List<AcademicUnitDto>>> listChildUnits(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok("Child academic units retrieved", academicService.listChildUnits(institutionId, id)));
    }

    @GetMapping("/subjects")
    @Operation(summary = "List subjects or courses")
    public ResponseEntity<ApiResponse<List<SubjectDto>>> listSubjects(@AuthenticationPrincipal StarPrincipal principal) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok("Subjects retrieved", academicService.listSubjects(institutionId)));
    }

    @PostMapping("/subjects")
    @PreAuthorize("hasAuthority('academic.manage')")
    @Operation(summary = "Create subject or course")
    public ResponseEntity<ApiResponse<SubjectDto>> createSubject(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody CreateSubjectRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Subject created", academicService.createSubject(institutionId, request)));
    }

    @PostMapping("/academic-units/{id}/subjects")
    @PreAuthorize("hasAuthority('academic.manage')")
    @Operation(summary = "Assign a subject to a class or programme")
    public ResponseEntity<ApiResponse<UnitSubjectDto>> assignSubjectToUnit(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody AssignSubjectToUnitRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Subject assigned to academic unit", academicService.assignSubjectToUnit(institutionId, id, request)));
    }

    @GetMapping("/academic-units/{id}/subjects")
    @Operation(summary = "List subjects assigned to an academic unit")
    public ResponseEntity<ApiResponse<List<UnitSubjectDto>>> listUnitSubjects(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok("Assigned subjects retrieved", academicService.listUnitSubjects(institutionId, id)));
    }
}
